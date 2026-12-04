"""US#10 -- a rodada de UM arquivo, encadeada.

Disparada pela georural_descoberta, nunca por agenda propria: quem
decide o que roda e a varredura.

A PUBLICACAO fica fora da cadeia de proposito. No enum Etapa ela e a
unica com automatica() == false: publicar versao e decisao de gente, e
uma vez publicada nao da para despublicar.
"""

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import pendulum

try:
    from airflow.sdk import dag, get_current_context, task
except ImportError:
    from airflow.decorators import dag, task
    from airflow.operators.python import get_current_context

import georural_api as api
from airflow.exceptions import AirflowSkipException



@dag(
    dag_id="georural_pipeline",
    schedule=None,
    catchup=False,
    start_date=pendulum.datetime(2026, 1, 1, tz="UTC"),
    # 1, e nao 4: um conjunto so admite uma rodada aberta por vez. Em
    # paralelo, a segunda rodada do MESMO conjunto leva 409 do proprio
    # sistema. O Airflow so sabe limitar por DAG, nao por conjunto,
    # entao o limite tem que ser o do caso mais restrito.
    max_active_runs=1,
    default_args={"retries": 0},
    tags=["georural", "US#10"],
)
def georural_pipeline():

    @task
    def abrir():
        conf = (get_current_context()["dag_run"].conf or {})
        arquivo_id = conf.get("arquivoId")
        if not arquivo_id:
            raise ValueError('Dispare com conf {"arquivoId": N}.')

        resposta = api.processar_arquivo(arquivo_id)
        rodada = resposta["rodada"]
        print("Rodada {} aberta para o arquivo {} ({}).".format(
            rodada, arquivo_id, resposta.get("arquivoNome")))
        return rodada

    @task
    def executar(rodada):
        resultado = api.executar(rodada)
        for passo in resultado.get("passos", []):
            print("  {:<12} {:<13} {}".format(
                passo.get("etapa", ""), passo.get("situacao", ""),
                passo.get("mensagem", "")))

        passos = resultado.get("passos", [])
        permitidas = {"JA_CONCLUIDA", "CONCLUIDA", "COM_RESSALVA"}
        if resultado.get("completou") is True and passos and all(
                p.get("situacao") in permitidas for p in passos):
            print("A cadeia automatica rodou ate o fim.")
        elif (resultado.get("completou") is False
              and resultado.get("parouEm") in {"CALCULO", "PUBLICACAO"}
              and passos and passos[-1].get("etapa") == resultado.get("parouEm")
              and passos[-1].get("situacao") == "MANUAL"
              and all(p.get("situacao") in permitidas for p in passos[:-1])):
            raise AirflowSkipException("Aguardando calculo ou publicacao; cadeia incompleta.")
        else:
            raise RuntimeError("Pipeline incompleto ou falhou em {}: {}".format(
                resultado.get("parouEm"), passos[-1].get("mensagem") if passos else "sem passos"))
        return rodada

    @task(trigger_rule="all_done")
    def encerrar(rodada=None):
        if not rodada:
            print("Nenhuma rodada foi aberta; nada a encerrar.")
            return

        # all_done: encerra mesmo se a cadeia falhou. Um conjunto so
        # admite uma rodada aberta por vez -- deixar aberta travaria
        # todos os arquivos seguintes desse conjunto.
        estado = api.estado(rodada)
        if estado.get("requerIndicador") is True:
            ultimas = {}
            for etapa in estado.get("etapas", []):
                nome = etapa["nome"]
                if nome not in ultimas or etapa["tentativa"] > ultimas[nome]["tentativa"]:
                    ultimas[nome] = etapa
            falha = any(e.get("situacao") == "FALHOU" for e in ultimas.values())
            v = ultimas.get("VALIDACAO", {})
            q = ultimas.get("QUALIDADE", {})
            falha = falha or bool(v and v.get("situacao") == "COM_RESSALVA" and not (v.get("resultado") or {}).get("aptoParaTratamento"))
            if not falha and ultimas.get("PUBLICACAO", {}).get("situacao") != "CONCLUIDA":
                print("Rodada mantida aberta: indicador pendente.")
                return
        api.encerrar(rodada)
        final = api.estado(rodada)
        if final.get("aberta") is not False:
            raise RuntimeError("Rodada {} nao foi encerrada.".format(rodada))
        print("Rodada {} encerrada.".format(rodada))
        for etapa in final.get("etapas", []):
            print("  {:<12} {}".format(etapa.get("nome", ""), etapa.get("situacao", "")))

    @task
    def veredito():
        # Esta task existe por um defeito real: sem ela o encerrar era a
        # unica folha da DAG, e como ele tem trigger_rule="all_done" ele
        # ficava VERDE mesmo com o abrir falhando -- a rodada inteira
        # reportava success com o pipeline morto. Verde que e falha e
        # pior que vermelho que nao e: o painel mente e ninguem olha.
        #
        # Com trigger_rule padrao (all_success), qualquer falha acima
        # deixa esta task em upstream_failed e a rodada vermelha.
        print("Pipeline concluido sem falha.")

    aberta = abrir()
    rodou = executar(aberta)
    fechada = encerrar(aberta)
    conferido = veredito()

    rodou >> fechada
    [rodou, fechada] >> conferido


georural_pipeline()
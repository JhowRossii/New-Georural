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

        if resultado.get("completou"):
            print("A cadeia automatica rodou ate o fim.")
        else:
            # Nao e falha: CALCULO precisa de regra escolhida por gente,
            # e PUBLICACAO e decisao.
            print("Parou em {}, que nao e automatica. Isto NAO e falha.".format(
                resultado.get("parouEm")))
        return rodada

    @task(trigger_rule="all_done")
    def encerrar(rodada=None):
        if not rodada:
            print("Nenhuma rodada foi aberta; nada a encerrar.")
            return

        # all_done: encerra mesmo se a cadeia falhou. Um conjunto so
        # admite uma rodada aberta por vez -- deixar aberta travaria
        # todos os arquivos seguintes desse conjunto.
        try:
            api.encerrar(rodada)
            print("Rodada {} encerrada.".format(rodada))
        except api.ErroDaApi as erro:
            print("Nao deu para encerrar {}: {}".format(rodada, erro))

        final = api.estado(rodada)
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
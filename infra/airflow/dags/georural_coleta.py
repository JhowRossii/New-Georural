"""US#29 -- busca o arquivo na fonte, sozinho, antes da varredura.

Roda as 4h30, meia hora antes da georural_descoberta: o que a coleta
trouxer de madrugada ja entra na varredura das 5h do mesmo dia.

Coletar duas vezes no mesmo mes com a fonte inalterada devolve
DUPLICADO, nao copia: a identidade (conjunto, competencia, hash) ja
resolve a idempotencia. Por isso esta DAG nao precisa de controle
proprio de "ja busquei hoje".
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
    dag_id="georural_coleta",
    schedule="30 4 * * *",
    catchup=False,
    start_date=pendulum.datetime(2026, 1, 1, tz="UTC"),
    max_active_runs=1,
    default_args={"retries": 1},
    tags=["georural", "US#29"],
)
def georural_coleta():

    @task
    def alvos():
        conf = (get_current_context()["dag_run"].conf or {})
        so_este = conf.get("conjuntoId")

        escolhidos = []
        lista = api.conjuntos()
        for conjunto in lista:
            identidade = api.identificador(conjunto)
            forma = str(conjunto.get("formaEntrada") or "").upper()

            if so_este and identidade != so_este:
                continue
            if forma not in ("API", "AMBOS"):
                continue
            escolhidos.append(identidade)

        if not escolhidos and lista:
            # Se nenhum casou, mostra o que veio. Campo com outro nome e
            # a causa mais provavel, e assim ela aparece no log em vez de
            # virar "a DAG nao faz nada".
            print("Nenhum conjunto com entrada por API. Campos do primeiro: {}".format(
                sorted(lista[0].keys())))

        print("{} de {} conjunto(s) buscam sozinhos.".format(len(escolhidos), len(lista)))
        return escolhidos

    @task(max_active_tis_per_dag=1)
    def buscar(conjunto_id):
        # Um por vez: a coleta grava na zona bruta e um GeoJSON estadual
        # passa de 1 GB. Varios em paralelo competem por rede e disco
        # sem adiantar nada.
        resposta = api.coletar(conjunto_id, processar=False)
        envio = resposta.get("envio") or {}
        print("Conjunto {} ({}): {} bytes de {}, desfecho {} -- {}".format(
            conjunto_id, resposta.get("conjuntoNome"),
            resposta.get("bytesBaixados"), resposta.get("endereco"),
            envio.get("situacao"), envio.get("motivo")))
        return envio.get("arquivoId")

    buscar.expand(conjunto_id=alvos())


georural_coleta()
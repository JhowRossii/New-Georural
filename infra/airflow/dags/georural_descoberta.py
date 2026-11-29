"""US#10 -- a varredura: acha o que esta pendente e dispara uma rodada
por arquivo.

Uma varredura diaria, nao cinco por periodicidade. Periodicidade diz de
quanto em quanto tempo a FONTE publica, nao de quanto em quanto tempo
nos devemos procurar; varrer todo dia e pegar o pendente cobre todas as
cadencias com um quinto dos arquivos.

A trava contra reprocessar em laco e o run_id: ele e derivado do
arquivo, entao a segunda varredura pede o mesmo run_id, o Airflow recusa
e o disparo fica *skipped* em vez de vermelho. Uma rodada por arquivo,
nao uma por varredura.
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

try:
    from airflow.providers.standard.operators.trigger_dagrun import TriggerDagRunOperator
except ImportError:
    from airflow.operators.trigger_dagrun import TriggerDagRunOperator

import georural_api as api


@dag(
    dag_id="georural_descoberta",
    schedule="0 5 * * *",
    catchup=False,
    start_date=pendulum.datetime(2026, 1, 1, tz="UTC"),
    max_active_runs=1,
    default_args={"retries": 1},
    tags=["georural", "US#10"],
)
def georural_descoberta():

    @task
    def procurar():
        conf = (get_current_context()["dag_run"].conf or {})
        alvo = conf.get("conjuntoId")
        teto = int(conf.get("maxDisparos", 50))

        lista = api.pendentes(alvo, teto)
        print("{} arquivo(s) pendente(s){}.".format(
            len(lista), " no conjunto " + str(alvo) if alvo else ""))

        disparos = []
        for item in lista:
            arquivo_id = item.get("arquivoId")
            conjunto_id = item.get("conjuntoId")

            if not item.get("disparavel"):
                # Cada arquivo que NAO dispara sai com o motivo. Sem
                # isto, "a varredura nao fez nada" nao se distingue de
                # "a varredura esta quebrada".
                print("  [parado] {} ({}): {}".format(
                    item.get("nomeOriginal"), arquivo_id, item.get("porQue")))
                continue

            run_id = "georural-c{}-a{}".format(conjunto_id, arquivo_id)
            print("  [{}] {} -- {}".format(
                run_id, item.get("nomeOriginal"), item.get("porQue")))
            disparos.append({
                "conf": {"conjuntoId": conjunto_id, "arquivoId": arquivo_id},
                "trigger_run_id": run_id,
            })

        print("{} disparo(s).".format(len(disparos)))
        return disparos

    # .partial().expand_kwargs() e nao .execute(): no Airflow 3 o
    # execute() do TriggerDagRunOperator nao dispara nada -- ele levanta
    # DagRunTriggerException para o supervisor resolver, entao um
    # try/except em volta engoliria justamente o que faz o disparo
    # acontecer. De brinde, cada arquivo vira uma instancia propria na
    # interface.
    TriggerDagRunOperator.partial(
        task_id="disparar",
        trigger_dag_id="georural_pipeline",
        wait_for_completion=False,
        reset_dag_run=False,
        skip_when_already_exists=True,
    ).expand_kwargs(procurar())


georural_descoberta()
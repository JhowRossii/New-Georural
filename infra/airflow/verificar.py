"""Prova que as DAGs conseguem trabalhar -- sem disparar nada.

Roda de dentro do container, com a mesma configuracao que as DAGs usam:

    docker compose exec airflow-scheduler python /opt/airflow/verificar.py

Existe porque "a DAG falhou" tem causas de naturezas diferentes -- rede,
token, rota -- e descobrir qual pelo log de uma task as 5h da manha e
caro. Aqui cada uma sai separada, em segundos.

Sai com codigo 1 se algo nao respondeu.
"""

import sys

sys.path.insert(0, "/opt/airflow/dags")

import georural_api as api

falhas = []


def passo(numero, titulo):
    print("")
    print("{}. {}".format(numero, titulo))


print("API:     {}".format(api.API))
print("Issuer:  {}".format(api.ISSUER or "(NAO DEFINIDO)"))
print("Cliente: {}".format(api.CLIENT_ID))
print("Secret:  {}".format("definido" if api.CLIENT_SECRET else "NAO DEFINIDO"))

passo(1, "Token no Keycloak")
try:
    api.token()
    print("  ok    token obtido por client_credentials")
except Exception as erro:
    print("  FALHOU  {}".format(erro))
    print("")
    print("Sem token nada adiante funciona. Causas comuns:")
    print("  - secret errado no .env do Airflow")
    print("  - o Keycloak nao esta de pe (docker compose -f ../docker-compose.yml ps)")
    print("  - GEORURAL_ISSUER com localhost em vez de host.docker.internal")
    sys.exit(1)

passo(2, "GET /api/v1/conjuntos")
lista = []
try:
    lista = api.conjuntos()
    print("  ok    {} conjunto(s) cadastrado(s)".format(len(lista)))
    if lista:
        print("        campos do primeiro: {}".format(sorted(lista[0].keys())))
except Exception as erro:
    print("  FALHOU  {}".format(erro))
    falhas.append("conjuntos")

passo(3, "Quais conjuntos buscam sozinhos (US#29)")
busca_sozinho = []
for conjunto in lista:
    forma = str(conjunto.get("formaEntrada") or "").upper()
    if forma in ("API", "AMBOS"):
        busca_sozinho.append(conjunto)
        print("  {:<4} {:<34} {}".format(
            api.identificador(conjunto), str(conjunto.get("nome"))[:34], forma))
if not busca_sozinho:
    print("  nenhum -- a georural_coleta nao teria o que buscar")

passo(4, "GET /api/v1/lotes/pendentes")
pendentes = []
try:
    pendentes = api.pendentes(None, 50)
    print("  ok    {} arquivo(s) pendente(s)".format(len(pendentes)))
except Exception as erro:
    print("  FALHOU  {}".format(erro))
    falhas.append("pendentes")

passo(5, "O que a varredura dispararia agora (nada foi disparado)")
disparariam = [p for p in pendentes if p.get("disparavel")]
if not disparariam:
    print("  nada -- suba um arquivo pelo portal antes de testar a varredura")
for item in disparariam:
    print("  georural-c{}-a{}   {}".format(
        item.get("conjuntoId"), item.get("arquivoId"), item.get("nomeOriginal")))

passo(6, "O que fica parado, e por que")
parados = [p for p in pendentes if not p.get("disparavel")]
if not parados:
    print("  nenhum")
for item in parados:
    print("  {} ({}): {}".format(
        item.get("nomeOriginal"), item.get("arquivoId"), item.get("porQue")))

print("")
if falhas:
    print("NAO respondeu: {}. As DAGs vao falhar nisso.".format(", ".join(falhas)))
    sys.exit(1)

print("Tudo que as DAGs precisam respondeu.")
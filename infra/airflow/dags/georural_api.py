"""Cliente da API do GeoRural usado pelas DAGs.

NAO importa nada do Airflow, de proposito: assim este mesmo arquivo roda
pelo verificar.py, fora do agendador, e da para provar a integracao
antes de existir DAG nenhuma. Foi isso que no projeto anterior separou
"a rede nao chega na API" de "a DAG esta errada".

Tambem nao usa requests: urllib e biblioteca padrao, entao o container
sobe sem instalar nada.
"""

import json
import os
import time
import urllib.error
import urllib.parse
import urllib.request

API = os.environ.get("GEORURAL_API", "http://host.docker.internal:8080").rstrip("/")
ISSUER = os.environ.get("GEORURAL_ISSUER", "").rstrip("/")
CLIENT_ID = os.environ.get("GEORURAL_CLIENT_ID", "georural-airflow")
CLIENT_SECRET = os.environ.get("GEORURAL_CLIENT_SECRET", "")

# Uma etapa de tratamento de pacote estadual leva minutos. Timeout curto
# aqui transformaria trabalho em andamento em falha.
TEMPO_LIMITE = 1800


class ErroDaApi(Exception):
    def __init__(self, metodo, rota, status, corpo):
        self.status = status
        self.corpo = corpo
        super().__init__("{} {} respondeu {}: {}".format(
            metodo, rota, status, (corpo or "")[:500]))


_token = {"valor": None, "expira_em": 0.0}


def token():
    """Token da conta de maquina, renovado com 30 segundos de folga.

    O token do Keycloak expira em 300s. Uma etapa longa passa disso, e um
    401 no meio do pipeline vira um FALHOU que parece defeito do sistema
    e nao e -- ja aconteceu uma vez, em teste manual. A folga evita.
    """
    agora = time.time()
    if _token["valor"] and agora < _token["expira_em"]:
        return _token["valor"]

    if not ISSUER:
        raise RuntimeError("GEORURAL_ISSUER nao esta no .env do Airflow.")
    if not CLIENT_SECRET:
        raise RuntimeError("GEORURAL_CLIENT_SECRET nao esta no .env do Airflow.")

    corpo = urllib.parse.urlencode({
        "grant_type": "client_credentials",
        "client_id": CLIENT_ID,
        "client_secret": CLIENT_SECRET,
    }).encode("utf-8")

    pedido = urllib.request.Request(
        ISSUER + "/protocol/openid-connect/token",
        data=corpo,
        headers={"Content-Type": "application/x-www-form-urlencoded"},
        method="POST")

    try:
        with urllib.request.urlopen(pedido, timeout=30) as resposta:
            dados = json.loads(resposta.read().decode("utf-8"))
    except urllib.error.HTTPError as erro:
        detalhe = erro.read().decode("utf-8", "replace")
        raise ErroDaApi("POST", "/protocol/openid-connect/token",
                        erro.code, detalhe) from None

    _token["valor"] = dados["access_token"]
    _token["expira_em"] = agora + float(dados.get("expires_in", 300)) - 30
    return _token["valor"]


def _chamar(metodo, rota, params=None, corpo=None):
    url = API + rota
    if params:
        limpos = {c: v for c, v in params.items() if v is not None}
        if limpos:
            url = url + "?" + urllib.parse.urlencode(limpos)

    cabecalhos = {"Authorization": "Bearer " + token(), "Accept": "application/json"}
    dados = None
    if corpo is not None:
        dados = json.dumps(corpo).encode("utf-8")
        cabecalhos["Content-Type"] = "application/json"

    pedido = urllib.request.Request(url, data=dados, headers=cabecalhos, method=metodo)
    try:
        with urllib.request.urlopen(pedido, timeout=TEMPO_LIMITE) as resposta:
            texto = resposta.read().decode("utf-8")
    except urllib.error.HTTPError as erro:
        detalhe = erro.read().decode("utf-8", "replace")
        raise ErroDaApi(metodo, rota, erro.code, detalhe) from None

    return json.loads(texto) if texto.strip() else None


def itens(resposta):
    """Aceita lista crua ou pagina, em vez de supor qual das duas vem."""
    if resposta is None:
        return []
    if isinstance(resposta, list):
        return resposta
    if isinstance(resposta, dict):
        for chave in ("itens", "content", "conteudo"):
            if isinstance(resposta.get(chave), list):
                return resposta[chave]
    return []


def identificador(conjunto):
    """O id do conjunto, sem depender do nome exato do campo."""
    for chave in ("id", "conjuntoId", "conId"):
        if conjunto.get(chave) is not None:
            return conjunto[chave]
    return None


def conjuntos():
    return itens(_chamar("GET", "/api/v1/conjuntos", {"tamanho": 200}))


def pendentes(conjunto_id=None, limite=50):
    return _chamar("GET", "/api/v1/lotes/pendentes",
                   {"conjunto": conjunto_id, "limite": limite}) or []


def processar_arquivo(arquivo_id):
    return _chamar("POST", "/api/v1/arquivos/{}/processar".format(arquivo_id))


def executar(rodada):
    return _chamar("POST", "/api/v1/rodadas/{}/executar".format(
        urllib.parse.quote(str(rodada))))


def encerrar(rodada):
    return _chamar("POST", "/api/v1/rodadas/{}/encerrar".format(
        urllib.parse.quote(str(rodada))))


def estado(rodada):
    return _chamar("GET", "/api/v1/rodadas/{}".format(
        urllib.parse.quote(str(rodada))))


def coletar(conjunto_id, processar=False, competencia=None):
    return _chamar("POST", "/api/v1/conjuntos/{}/coletar".format(conjunto_id),
                   {"processar": "true" if processar else "false",
                    "competencia": competencia})
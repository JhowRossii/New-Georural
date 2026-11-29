# Roteiro de implantacao — US#11.08

Sobe o GeoRural do zero numa VM Ubuntu da OCI. O banco (Oracle
Autonomous) e o data lake (OCI Object Storage) **nao** sao tocados:
continuam onde estao.

## O que fica no ar

| Endereco | O que e |
|---|---|
| `https://<portal>` | portal Vue |
| `https://<portal>/api/...` | a API, na MESMA origem — por isso nao ha CORS |
| `https://<auth>` | Keycloak |
| `https://<airflow>` | Airflow |

## Antes de comecar

1. VM Ubuntu 24.04 `VM.Standard.A1.Flex`, 2 OCPU / 12 GB, com IP publico.
2. Na console da OCI: **VCN → Security Lists → Default → Add Ingress
   Rules**, duas regras `0.0.0.0/0` TCP para as portas **80** e **443**.
3. Tres nomes no duckdns.org apontando para o IP da VM.
4. A wallet do Oracle e o `config` + chave privada da OCI em maos.

## Passo a passo

```bash
# na VM
bash preparar-vm.sh
# saia e entre de novo no SSH, para o grupo docker valer
```

```powershell
# na sua maquina: copiar os segredos
scp -i <chave> -r <pasta-da-wallet>\*   ubuntu@<IP>:/opt/georural/wallet/
scp -i <chave> -r <pasta-do-oci>\*      ubuntu@<IP>:/opt/georural/oci/
```

Depois, **dentro de `/opt/georural/oci/config`**, a linha `key_file`
precisa apontar para o caminho de dentro do container:

```
key_file=/home/georural/.oci/<nome-da-chave>.pem
```

```bash
# de volta na VM
cd ~/georural/infra/deploy
cp .env.exemplo .env
nano .env          # preencher senhas e dominios
bash subir.sh
```

## Depois da primeira subida

O realm e importado do JSON versionado, mas os **clientes apontam para
localhost**. Entre em `https://<auth>`, realm `georural`, e ajuste:

- cliente `georural-front`: *Valid redirect URIs* e *Web origins* para
  `https://<portal>/*`
- cliente `georural-airflow`: copie o *Client secret* para o
  `GEORURAL_CLIENT_SECRET` do `.env` e rode `docker compose up -d`

Depois:

```bash
docker compose exec airflow-scheduler python /opt/airflow/verificar.py
```

A ultima linha tem que ser **"Tudo que as DAGs precisam respondeu"**.

## Quando der errado

| Sintoma | Causa provavel |
|---|---|
| O site nao abre, mas a VM responde ao SSH | faltou abrir 80/443 na Security List **ou** no iptables de dentro |
| Certificado nao emite | o nome do DuckDNS ainda nao aponta para o IP, ou a 80 esta fechada |
| Toda chamada da API volta 401 | `KC_HOSTNAME` e `KEYCLOAK_ISSUER_URI` diferentes, nem que seja por uma barra |
| Login redireciona e volta com erro | redirect URI do `georural-front` ainda em localhost |
| A API sobe e morre no Flyway | wallet vazia, ou `TNS_NAME` errado |
| Data lake responde erro de chave | `key_file` no config da OCI apontando para o caminho da VM em vez do caminho de dentro do container |
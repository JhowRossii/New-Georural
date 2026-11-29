#!/usr/bin/env bash
# Sobe a pilha do GeoRural. Idempotente: rodar de novo nao regenera
# segredo nem apaga dado.
#
#   cd ~/georural/infra/deploy && bash subir.sh
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f .env ]; then
    echo "Nao existe .env. Copie o .env.exemplo, preencha e rode de novo:"
    echo "    cp .env.exemplo .env && nano .env"
    exit 1
fi

# Gera os dois segredos do Airflow se estiverem vazios. Eles nao tem
# valor de negocio nenhum -- so precisam existir e ser iguais em todos
# os containers.
gerar_se_vazio() {
    local chave="$1" valor="$2"
    if grep -qE "^${chave}=$" .env; then
        sed -i "s|^${chave}=$|${chave}=${valor}|" .env
        echo "    ${chave} gerado"
    fi
}
gerar_se_vazio AIRFLOW_FERNET_KEY "$(openssl rand -base64 32 | tr '+/' '-_')"
gerar_se_vazio AIRFLOW_JWT_SECRET "$(openssl rand -base64 64 | tr -d '\n' | tr '+/' '-_' | tr -d '=')"

echo "--- conferindo o que falta preencher"
faltando=$(grep -E '^[A-Z_]+=$' .env | cut -d= -f1 || true)
if [ -n "$faltando" ]; then
    echo "Estas variaveis estao vazias no .env:"
    echo "$faltando" | sed 's/^/    /'
    exit 1
fi

echo "--- conferindo os segredos montados"
[ -n "$(ls -A /opt/georural/wallet 2>/dev/null)" ] || { echo "ERRO: /opt/georural/wallet esta vazia."; exit 1; }
[ -f /opt/georural/oci/config ] || { echo "ERRO: falta /opt/georural/oci/config."; exit 1; }
if ! grep -q '^key_file=/home/georural/.oci/' /opt/georural/oci/config; then
    echo "AVISO: o key_file do config da OCI nao aponta para /home/georural/.oci/."
    echo "       Esse e o caminho DENTRO do container; o da VM nao vale."
    echo "       Corrija antes de seguir, senao o data lake responde erro de chave."
    exit 1
fi

echo "--- construindo (a primeira vez demora, o Maven baixa tudo)"
docker compose build

echo "--- subindo"
docker compose up -d

echo "--- esperando a API ficar saudavel"
for _ in $(seq 1 60); do
    estado=$(docker compose ps --format '{{.Service}} {{.Health}}' 2>/dev/null | awk '$1=="api"{print $2}')
    [ "$estado" = "healthy" ] && break
    sleep 10
done

echo ""
docker compose ps
echo ""
echo "Senha do admin do Airflow:"
cat ../airflow/config/senhas-admin.json 2>/dev/null || echo "  (ainda nao gerada)"
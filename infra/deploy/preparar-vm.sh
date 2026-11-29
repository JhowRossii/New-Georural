#!/usr/bin/env bash
# Prepara uma VM Ubuntu da OCI para receber o GeoRural.
# Roda UMA vez, como ubuntu:   bash preparar-vm.sh
set -euo pipefail

echo "--- 1. pacotes"
sudo apt-get update -qq
sudo apt-get install -y -qq ca-certificates curl gnupg git

echo "--- 2. Docker"
if ! command -v docker >/dev/null 2>&1; then
    sudo install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg \
        | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
    sudo chmod a+r /etc/apt/keyrings/docker.gpg
    echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] \
https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
        | sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
    sudo apt-get update -qq
    sudo apt-get install -y -qq docker-ce docker-ce-cli containerd.io \
        docker-buildx-plugin docker-compose-plugin
    sudo usermod -aG docker "$USER"
    echo "    Docker instalado. Saia e entre de novo no SSH para usar sem sudo."
else
    echo "    ja instalado"
fi

echo "--- 3. firewall de dentro da maquina"
# A imagem Ubuntu da OCI vem com iptables descartando tudo menos a 22.
# Abrir so na Security List da console NAO basta: o pacote chega na
# placa de rede e morre aqui dentro. E a causa numero um de "criei a VM
# e o site nao abre".
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80  -j ACCEPT || true
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT || true
if command -v netfilter-persistent >/dev/null 2>&1; then
    sudo netfilter-persistent save
else
    sudo apt-get install -y -qq iptables-persistent
    sudo netfilter-persistent save
fi

echo "--- 4. pastas dos segredos"
sudo mkdir -p /opt/georural/wallet /opt/georural/oci
sudo chown -R "$USER":"$USER" /opt/georural
chmod 700 /opt/georural/oci
echo "    /opt/georural/wallet  <- copie a wallet do Oracle para ca"
echo "    /opt/georural/oci     <- copie o config e a chave da OCI para ca"

echo ""
echo "Pronto. Proximo passo: copiar os segredos e rodar subir.sh"
# Imagem da API. Multi-stage: o Maven e as dependencias ficam no estagio de
# build e nao entram na imagem final.
#
# A maquina da OCI e ARM (aarch64). As duas imagens base abaixo sao
# multi-arquitetura, e Java e independente de arquitetura -- o mesmo
# Dockerfile serve para o seu Windows e para a VM.
#
# NENHUM segredo entra aqui. A wallet do Oracle e o config da OCI sao
# montados como volume em tempo de execucao. E criterio de aceitacao da
# US#11.03: nenhuma credencial no codigo ou no repositorio.

# --- Estagio 1: build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src

# O pom sozinho primeiro: enquanto ele nao mudar, o Docker reaproveita a
# camada de dependencias e o build seguinte nao baixa tudo de novo.
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline -DskipTests || true

COPY src ./src
# Sem testes: eles precisam do Oracle de pe, e o build da imagem nao tem.
RUN mvn -B -ntp clean package -DskipTests

# --- Estagio 2: execucao
FROM eclipse-temurin:21-jre

# curl para o healthcheck do compose. Sem ele o Caddy mandaria trafego
# para uma API que ainda esta subindo o Flyway.
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/*

# Usuario proprio: a aplicacao nao tem motivo para ser root dentro do
# container, e o HOME dele e onde o SDK da OCI procura o .oci/config.
RUN useradd --create-home --uid 10001 georural \
 && mkdir -p /app /app/wallet /home/georural/.oci \
 && chown -R georural:georural /app /home/georural

WORKDIR /app
COPY --from=build /src/target/*.jar /app/georural.jar

USER georural
ENV HOME=/home/georural

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=120s --retries=5 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1

# MaxRAMPercentage e nao -Xmx: o limite vem do container, entao a JVM
# acompanha se amanha a VM crescer.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/georural.jar"]
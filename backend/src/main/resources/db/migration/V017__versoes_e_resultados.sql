-- US#04 (IAE) e US#15 (versao publicada imutavel).
--
-- Uma versao e um retrato: indicador, regra, competencia, os insumos
-- que entraram e os resultados que sairam, com um hash que muda se
-- qualquer um deles mudar. Publicada, nao se altera mais -- e o gatilho
-- do R__6 e quem garante, nao a boa vontade de quem escreve o UPDATE.

CREATE TABLE VERSAO_RESULTADO (
    ver_id           NUMBER        GENERATED ALWAYS AS IDENTITY,
    ver_indicador    VARCHAR2(10)  NOT NULL,
    rec_id           NUMBER        NOT NULL,
    ver_competencia  VARCHAR2(7)   NOT NULL,
    ver_situacao     VARCHAR2(12)  DEFAULT 'CALCULADA' NOT NULL,
    ver_registros    NUMBER(9)     DEFAULT 0 NOT NULL,
    ver_hash         VARCHAR2(64),
    ver_calculada_em TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    ver_publicada_em TIMESTAMP,
    usu_id           NUMBER,
    CONSTRAINT pk_versao_resultado PRIMARY KEY (ver_id),
    CONSTRAINT fk_versao_regra   FOREIGN KEY (rec_id) REFERENCES REGRA_CALCULO (rec_id),
    CONSTRAINT fk_versao_usuario FOREIGN KEY (usu_id) REFERENCES USUARIO (usu_id),
    CONSTRAINT ck_versao_situacao CHECK (ver_situacao IN ('CALCULADA','PUBLICADA')),
    CONSTRAINT ck_versao_competencia CHECK (REGEXP_LIKE(ver_competencia, '^[0-9]{4}-[0-9]{2}$')),
    CONSTRAINT ck_versao_publicada CHECK (
        (ver_situacao = 'PUBLICADA' AND ver_publicada_em IS NOT NULL AND ver_hash IS NOT NULL)
     OR (ver_situacao = 'CALCULADA' AND ver_publicada_em IS NULL))
);

COMMENT ON COLUMN VERSAO_RESULTADO.ver_hash IS 'Hash encadeado sobre cabecalho, insumos, parametros da regra e resultados, em ordem deterministica. STANDARD_HASH nao aceita CLOB neste banco, por isso encadeado em vez de um hash unico sobre o texto todo.';

-- Quais execucoes alimentaram esta versao. E o que torna o numero
-- reproduzivel, e e tambem o inicio da linhagem da US#16.
CREATE TABLE VERSAO_INSUMO (
    vin_id      NUMBER       GENERATED ALWAYS AS IDENTITY,
    ver_id      NUMBER       NOT NULL,
    exe_id      NUMBER       NOT NULL,
    vin_papel   VARCHAR2(20) NOT NULL,
    vin_camada  VARCHAR2(120) NOT NULL,
    vin_feicoes NUMBER(9)    NOT NULL,
    CONSTRAINT pk_versao_insumo PRIMARY KEY (vin_id),
    CONSTRAINT uk_versao_insumo UNIQUE (ver_id, vin_papel),
    CONSTRAINT fk_insumo_versao   FOREIGN KEY (ver_id) REFERENCES VERSAO_RESULTADO (ver_id),
    CONSTRAINT fk_insumo_execucao FOREIGN KEY (exe_id) REFERENCES EXECUCAO_PIPELINE (exe_id)
);

CREATE TABLE RESULTADO_INDICADOR (
    rin_id            NUMBER        GENERATED ALWAYS AS IDENTITY,
    ver_id            NUMBER        NOT NULL,
    fet_id            NUMBER        NOT NULL,
    rin_identificador VARCHAR2(254),
    rin_area_base_ha  NUMBER        NOT NULL,
    rin_valor_ha      NUMBER        NOT NULL,
    rin_valor_pct     NUMBER        NOT NULL,
    rin_ocorrencias   NUMBER(9)     DEFAULT 0 NOT NULL,
    CONSTRAINT pk_resultado_indicador PRIMARY KEY (rin_id),
    CONSTRAINT fk_resultado_versao FOREIGN KEY (ver_id) REFERENCES VERSAO_RESULTADO (ver_id),
    CONSTRAINT fk_resultado_feicao FOREIGN KEY (fet_id) REFERENCES FEICAO_TRATADA (fet_id)
);

CREATE INDEX ix_resultado_versao ON RESULTADO_INDICADOR (ver_id, rin_identificador);

COMMENT ON COLUMN RESULTADO_INDICADOR.rin_valor_ha IS 'Area sobreposta medida contra a camada DISSOLVIDA: sobreposicao entre feicoes conta uma vez so.';
COMMENT ON COLUMN RESULTADO_INDICADOR.rin_ocorrencias IS 'Quantas feicoes da outra camada atingem este imovel. Pode ser maior que 1 sem que a area dobre.';

-- "Quais embargos atingem o imovel", da US#04. Generica de proposito:
-- o ISAP e o IDESMAT vao usar a mesma tabela com outra categoria.
CREATE TABLE RESULTADO_DETALHE (
    rde_id            NUMBER        GENERATED ALWAYS AS IDENTITY,
    rin_id            NUMBER        NOT NULL,
    rde_categoria     VARCHAR2(30)  NOT NULL,
    rde_identificador VARCHAR2(254),
    rde_area_ha       NUMBER        NOT NULL,
    rde_pct           NUMBER        NOT NULL,
    CONSTRAINT pk_resultado_detalhe PRIMARY KEY (rde_id),
    CONSTRAINT fk_detalhe_resultado FOREIGN KEY (rin_id) REFERENCES RESULTADO_INDICADOR (rin_id)
);

CREATE INDEX ix_detalhe_resultado ON RESULTADO_DETALHE (rin_id);

COMMENT ON TABLE RESULTADO_DETALHE IS 'Uma linha por feicao que atinge o imovel, com a identidade preservada. A SOMA destas areas pode passar de rin_valor_ha: no total a sobreposicao conta uma vez, aqui conta em cada feicao.';
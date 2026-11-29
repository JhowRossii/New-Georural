-- Esta migracao ja falhou uma vez no meio, no CREATE INDEX espacial, e
-- o Oracle nao desfaz DDL: as tabelas criadas antes do erro ficaram.
-- Por isso ela comeca derrubando o que uma tentativa anterior possa ter
-- deixado -- so as tres tabelas que ela mesma cria, e nenhuma outra.
DECLARE
    PROCEDURE derrubar_tabela(p_nome VARCHAR2) IS
    BEGIN
        EXECUTE IMMEDIATE 'DROP TABLE ' || p_nome || ' CASCADE CONSTRAINTS PURGE';
    EXCEPTION
        WHEN OTHERS THEN
            IF SQLCODE != -942 THEN RAISE; END IF;
    END;
    PROCEDURE derrubar_indice(p_nome VARCHAR2) IS
    BEGIN
        EXECUTE IMMEDIATE 'DROP INDEX ' || p_nome || ' FORCE';
    EXCEPTION
        WHEN OTHERS THEN
            IF SQLCODE != -1418 THEN RAISE; END IF;
    END;
BEGIN
    derrubar_indice('ix_municipio_geom');
    derrubar_tabela('FEICAO_MUNICIPIO');
    derrubar_tabela('MUNICIPIO');
    derrubar_tabela('INDICADOR');
END;
/
-- US#21: comparar os indicadores entre os 399 municipios do Parana.
--
-- Tres coisas que nao existiam no modelo:
--
-- 1. MUNICIPIO. A malha do IBGE ja foi ingerida e tratada -- as 399
--    feicoes estao na FEICAO_TRATADA, camada PR_Municipios_2025 --, mas
--    o LIMITE_RECORTE guarda so o DISSOLVIDO do estado: um poligono. Com
--    ele nao se compara municipio nenhum.
--
-- 2. O SENTIDO do indicador. "Pior primeiro" NAO e ordenar crescente: em
--    IRL valor alto e bom, em IAE valor alto e o problema. Sem este campo
--    a ordenacao nasce invertida em quatro dos sete, e em silencio. Mora
--    no banco, e nao num Map no Java, porque indicador novo tem que
--    nascer com o sentido declarado ou nao nascer.
--
-- 3. A atribuicao imovel -> municipio. Um imovel pode cair em mais de um;
--    a tabela guarda TODAS as intersecoes com a area de cada uma e marca
--    a maior como principal. O consolidado conta o imovel UMA vez, no
--    principal: somar o imovel inteiro nos dois inflaria o estado.

CREATE TABLE MUNICIPIO (
    mun_id          NUMBER        GENERATED ALWAYS AS IDENTITY,
    mun_codigo_ibge CHAR(7)       NOT NULL,
    mun_nome        VARCHAR2(120) NOT NULL,
    mun_uf          CHAR(2)       NOT NULL,
    mun_geom        SDO_GEOMETRY  NOT NULL,
    mun_area_ha     NUMBER,
    exe_id          NUMBER,
    mun_criado_em   TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,

    CONSTRAINT pk_municipio          PRIMARY KEY (mun_id),
    CONSTRAINT uk_municipio_ibge     UNIQUE (mun_codigo_ibge),
    CONSTRAINT fk_municipio_execucao FOREIGN KEY (exe_id) REFERENCES EXECUCAO_PIPELINE (exe_id),
    CONSTRAINT ck_municipio_ibge     CHECK (REGEXP_LIKE(mun_codigo_ibge, '^[0-9]{7}$'))
);

CREATE INDEX ix_municipio_nome ON MUNICIPIO (UPPER(mun_nome));

CREATE TABLE INDICADOR (
    ind_sigla      VARCHAR2(10)  NOT NULL,
    ind_nome       VARCHAR2(120) NOT NULL,
    ind_sentido    VARCHAR2(14)  NOT NULL,
    ind_unidade    VARCHAR2(30)  NOT NULL,
    ind_escala_min NUMBER,
    ind_escala_max NUMBER,

    CONSTRAINT pk_indicador         PRIMARY KEY (ind_sigla),
    CONSTRAINT ck_indicador_sigla   CHECK (
        ind_sigla IN ('IAE','IRL','ICV','IAPP','ISAP','IDESMAT','IFC')),
    CONSTRAINT ck_indicador_sentido CHECK (
        ind_sentido IN ('MAIOR_MELHOR','MENOR_MELHOR')),
    CONSTRAINT ck_indicador_escala  CHECK (
        (ind_escala_min IS NULL AND ind_escala_max IS NULL)
        OR (ind_escala_min < ind_escala_max))
);

-- O sentido sai da frase de cada US no backlog, nao de gosto:
--   ICV  "acompanhar o grau de conservacao"            -> mais e melhor
--   IRL  "comparada ao minimo do bioma"                -> mais e melhor
--   IAPP "quantos hectares precisam ser recuperados"   -> mais conservado e melhor
--   IAE  "sobreposicao com os embargos"                -> menos e melhor
--   ISAP "avaliar a conformidade com as areas protegidas" -> menos e melhor
--   IDES "supressoes de vegetacao depois do marco"     -> menos e melhor
--   IFC  "imoveis com maior ocorrencia de queimadas"   -> menos e melhor
--
-- Escala fixa de 0 a 100 nos seis percentuais: assim a legenda nao se
-- mexe ao trocar de versao, e legenda que se mexe faz comparar coisa
-- diferente pensando que e a mesma. O IFC fica SEM escala de proposito:
-- densidade de focos por mil hectares nao tem teto natural, entao as
-- faixas dele saem dos dados e a resposta avisa qual escala usou.
INSERT INTO INDICADOR (ind_sigla, ind_nome, ind_sentido, ind_unidade, ind_escala_min, ind_escala_max)
VALUES ('ICV', 'Cobertura vegetal nativa', 'MAIOR_MELHOR', 'percentual', 0, 100);
INSERT INTO INDICADOR (ind_sigla, ind_nome, ind_sentido, ind_unidade, ind_escala_min, ind_escala_max)
VALUES ('IRL', 'Reserva Legal', 'MAIOR_MELHOR', 'percentual', 0, 100);
INSERT INTO INDICADOR (ind_sigla, ind_nome, ind_sentido, ind_unidade, ind_escala_min, ind_escala_max)
VALUES ('IAPP', 'APP conservada', 'MAIOR_MELHOR', 'percentual', 0, 100);
INSERT INTO INDICADOR (ind_sigla, ind_nome, ind_sentido, ind_unidade, ind_escala_min, ind_escala_max)
VALUES ('IAE', 'Area embargada', 'MENOR_MELHOR', 'percentual', 0, 100);
INSERT INTO INDICADOR (ind_sigla, ind_nome, ind_sentido, ind_unidade, ind_escala_min, ind_escala_max)
VALUES ('ISAP', 'Sobreposicao a areas protegidas', 'MENOR_MELHOR', 'percentual', 0, 100);
INSERT INTO INDICADOR (ind_sigla, ind_nome, ind_sentido, ind_unidade, ind_escala_min, ind_escala_max)
VALUES ('IDESMAT', 'Desmatamento apos os marcos', 'MENOR_MELHOR', 'percentual', 0, 100);
INSERT INTO INDICADOR (ind_sigla, ind_nome, ind_sentido, ind_unidade, ind_escala_min, ind_escala_max)
VALUES ('IFC', 'Focos de calor', 'MENOR_MELHOR', 'focos por 1.000 ha', NULL, NULL);

CREATE TABLE FEICAO_MUNICIPIO (
    fet_id        NUMBER  NOT NULL,
    mun_id        NUMBER  NOT NULL,
    fmu_area_ha   NUMBER  NOT NULL,
    fmu_principal CHAR(1) DEFAULT 'N' NOT NULL,

    CONSTRAINT pk_feicao_municipio PRIMARY KEY (fet_id, mun_id),
    CONSTRAINT fk_fmu_feicao       FOREIGN KEY (fet_id) REFERENCES FEICAO_TRATADA (fet_id),
    CONSTRAINT fk_fmu_municipio    FOREIGN KEY (mun_id) REFERENCES MUNICIPIO (mun_id),
    CONSTRAINT ck_fmu_principal    CHECK (fmu_principal IN ('S','N')),
    CONSTRAINT ck_fmu_area         CHECK (fmu_area_ha > 0)
);

CREATE INDEX ix_fmu_municipio ON FEICAO_MUNICIPIO (mun_id);

-- Um principal por feicao, garantido por indice unico sobre expressao --
-- a mesma forma da trava de rodada aberta da M2.2. A regra fica no
-- banco, nao na disciplina de quem escreve o UPDATE.
CREATE UNIQUE INDEX uk_fmu_principal ON FEICAO_MUNICIPIO
    (CASE WHEN fmu_principal = 'S' THEN fet_id END);

DELETE FROM USER_SDO_GEOM_METADATA WHERE TABLE_NAME = 'MUNICIPIO';

INSERT INTO USER_SDO_GEOM_METADATA (TABLE_NAME, COLUMN_NAME, DIMINFO, SRID) VALUES
 ('MUNICIPIO','MUN_GEOM',
  SDO_DIM_ARRAY(SDO_DIM_ELEMENT('Longitude',-180,180,0.05),
                SDO_DIM_ELEMENT('Latitude', -90, 90,0.05)), 4674);

COMMIT;

CREATE INDEX ix_municipio_geom ON MUNICIPIO (mun_geom) INDEXTYPE IS MDSYS.SPATIAL_INDEX_V2;
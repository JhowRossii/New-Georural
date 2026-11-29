-- Zona tratada: US#01 (medida unica), US#32 (dissolve e padronizacao) e
-- US#09 (recorte pelo Parana e registro de cada transformacao).
--
-- A geometria mora aqui, em SIRGAS 2000 geodesico (4674), e e medida no
-- elipsoide. Medido neste banco: a celula de 0,1 grau da 11.186,9789 ha
-- no elipsoide contra 11.186,9775 da formula exata -- desvio de 1 parte
-- em 8 milhoes. A mesma celula projetada em 5880 (policonica) da
-- 11.210,0776, que infla 0,21%. Policonica nao e equivalente: serve
-- para desenhar, nao para medir.

CREATE TABLE LIMITE_RECORTE (
    lim_id         NUMBER        GENERATED ALWAYS AS IDENTITY,
    lim_codigo     VARCHAR2(10)  NOT NULL,
    lim_nome       VARCHAR2(120) NOT NULL,
    lim_geom       SDO_GEOMETRY  NOT NULL,
    lim_area_ha    NUMBER,
    lim_feicoes    NUMBER(9)     NOT NULL,
    arq_id         NUMBER,
    usu_id         NUMBER,
    lim_criado_em  TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    CONSTRAINT pk_limite_recorte PRIMARY KEY (lim_id),
    CONSTRAINT uk_limite_codigo  UNIQUE (lim_codigo),
    CONSTRAINT fk_limite_arquivo FOREIGN KEY (arq_id) REFERENCES ARQUIVO_BRUTO (arq_id),
    CONSTRAINT fk_limite_usuario FOREIGN KEY (usu_id) REFERENCES USUARIO (usu_id)
);

COMMENT ON TABLE  LIMITE_RECORTE IS 'Limites usados para recortar a zona tratada. O do Parana nasce de dissolver os 399 municipios do IBGE.';
COMMENT ON COLUMN LIMITE_RECORTE.lim_feicoes IS 'Quantas feicoes entraram no dissolve que produziu este limite.';

-- Uma linha por feicao. A identidade NAO se perde no dissolve: foi o
-- defeito do projeto anterior, onde dissolver os embargos antes de medir
-- apagava qual embargo era qual.
CREATE TABLE FEICAO_TRATADA (
    fet_id               NUMBER        GENERATED ALWAYS AS IDENTITY,
    exe_id               NUMBER        NOT NULL,
    arq_id               NUMBER        NOT NULL,
    con_id               NUMBER        NOT NULL,
    fet_camada           VARCHAR2(120) NOT NULL,
    fet_identificador    VARCHAR2(254),
    fet_geom             SDO_GEOMETRY  NOT NULL,
    fet_area_ha          NUMBER,
    fet_perimetro_m      NUMBER,
    fet_area_declarada_ha NUMBER,
    fet_area_antes_ha    NUMBER,
    fet_recortada        CHAR(1)       DEFAULT 'N' NOT NULL,
    fet_atributos        CLOB,
    fet_criado_em        TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    CONSTRAINT pk_feicao_tratada   PRIMARY KEY (fet_id),
    CONSTRAINT fk_feicao_execucao  FOREIGN KEY (exe_id) REFERENCES EXECUCAO_PIPELINE (exe_id),
    CONSTRAINT fk_feicao_arquivo   FOREIGN KEY (arq_id) REFERENCES ARQUIVO_BRUTO (arq_id),
    CONSTRAINT fk_feicao_conjunto  FOREIGN KEY (con_id) REFERENCES CONJUNTO_DADOS (con_id),
    CONSTRAINT ck_feicao_recortada CHECK (fet_recortada IN ('S','N')),
    CONSTRAINT ck_feicao_atributos CHECK (fet_atributos IS NULL OR fet_atributos IS JSON)
);

COMMENT ON COLUMN FEICAO_TRATADA.fet_area_ha IS 'Medida por PKG_GEO.area_ha. Gravada pelo gatilho, nunca pela aplicacao.';
COMMENT ON COLUMN FEICAO_TRATADA.fet_area_declarada_ha IS 'A area que a FONTE declara no atributo. Guardada para comparar, nunca para usar: no CAR de Coronel Domingos Soares ela diverge 0,25% da geometria.';
COMMENT ON COLUMN FEICAO_TRATADA.fet_area_antes_ha IS 'Area antes do recorte pelo limite, quando houve recorte.';

CREATE INDEX ix_feicao_execucao ON FEICAO_TRATADA (exe_id, fet_camada);
CREATE INDEX ix_feicao_arquivo  ON FEICAO_TRATADA (arq_id);

-- O dissolve de uma camada: a uniao de todas as feicoes dela numa
-- execucao. Fica separado justamente para nao destruir a identidade.
CREATE TABLE CAMADA_DISSOLVIDA (
    cdi_id         NUMBER        GENERATED ALWAYS AS IDENTITY,
    exe_id         NUMBER        NOT NULL,
    cdi_camada     VARCHAR2(120) NOT NULL,
    cdi_geom       SDO_GEOMETRY  NOT NULL,
    cdi_area_ha    NUMBER,
    cdi_feicoes    NUMBER(9)     NOT NULL,
    cdi_soma_partes_ha NUMBER,
    cdi_criado_em  TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    CONSTRAINT pk_camada_dissolvida PRIMARY KEY (cdi_id),
    CONSTRAINT uk_camada_dissolvida UNIQUE (exe_id, cdi_camada),
    CONSTRAINT fk_cdi_execucao FOREIGN KEY (exe_id) REFERENCES EXECUCAO_PIPELINE (exe_id)
);

COMMENT ON COLUMN CAMADA_DISSOLVIDA.cdi_soma_partes_ha IS 'Soma das areas individuais. Maior que cdi_area_ha quando ha sobreposicao: a diferenca E a sobreposicao.';

-- US#09: "com o registro de cada transformacao aplicada".
CREATE TABLE TRANSFORMACAO_APLICADA (
    tra_id         NUMBER        GENERATED ALWAYS AS IDENTITY,
    exe_id         NUMBER        NOT NULL,
    tra_ordem      NUMBER(4)     NOT NULL,
    tra_tipo       VARCHAR2(30)  NOT NULL,
    tra_camada     VARCHAR2(120),
    tra_entrou     NUMBER(9),
    tra_saiu       NUMBER(9),
    tra_detalhe    VARCHAR2(600),
    tra_aplicada_em TIMESTAMP    DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    CONSTRAINT pk_transformacao PRIMARY KEY (tra_id),
    CONSTRAINT uk_transformacao UNIQUE (exe_id, tra_ordem),
    CONSTRAINT fk_tra_execucao  FOREIGN KEY (exe_id) REFERENCES EXECUCAO_PIPELINE (exe_id),
    CONSTRAINT ck_tra_tipo CHECK (tra_tipo IN
        ('LEITURA','CORRECAO_GEOMETRIA','PADRONIZACAO','RECORTE','DISSOLVE','MEDIDA','DESCARTE'))
);

-- Metadado espacial: sem isto o indice espacial nao pode ser criado.
-- Em SRID geodesico as dimensoes sao grau, e a tolerancia e em metro.
DELETE FROM USER_SDO_GEOM_METADATA
 WHERE TABLE_NAME IN ('LIMITE_RECORTE','FEICAO_TRATADA','CAMADA_DISSOLVIDA');

INSERT INTO USER_SDO_GEOM_METADATA (TABLE_NAME, COLUMN_NAME, DIMINFO, SRID) VALUES
 ('LIMITE_RECORTE','LIM_GEOM',
  SDO_DIM_ARRAY(SDO_DIM_ELEMENT('Longitude',-180,180,0.05),
                SDO_DIM_ELEMENT('Latitude', -90, 90,0.05)), 4674);

INSERT INTO USER_SDO_GEOM_METADATA (TABLE_NAME, COLUMN_NAME, DIMINFO, SRID) VALUES
 ('FEICAO_TRATADA','FET_GEOM',
  SDO_DIM_ARRAY(SDO_DIM_ELEMENT('Longitude',-180,180,0.05),
                SDO_DIM_ELEMENT('Latitude', -90, 90,0.05)), 4674);

INSERT INTO USER_SDO_GEOM_METADATA (TABLE_NAME, COLUMN_NAME, DIMINFO, SRID) VALUES
 ('CAMADA_DISSOLVIDA','CDI_GEOM',
  SDO_DIM_ARRAY(SDO_DIM_ELEMENT('Longitude',-180,180,0.05),
                SDO_DIM_ELEMENT('Latitude', -90, 90,0.05)), 4674);

COMMIT;

CREATE INDEX ix_limite_geom ON LIMITE_RECORTE (lim_geom) INDEXTYPE IS MDSYS.SPATIAL_INDEX_V2;
CREATE INDEX ix_feicao_geom ON FEICAO_TRATADA (fet_geom) INDEXTYPE IS MDSYS.SPATIAL_INDEX_V2;
CREATE INDEX ix_cdi_geom    ON CAMADA_DISSOLVIDA (cdi_geom) INDEXTYPE IS MDSYS.SPATIAL_INDEX_V2;
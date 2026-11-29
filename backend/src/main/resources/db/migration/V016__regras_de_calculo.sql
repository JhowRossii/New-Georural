-- US#14: regras e parametros de calculo, com historico.
--
-- Append-only de proposito. "Manter o historico de cada mudanca"
-- significa que mudanca nao edita: cria versao nova. Assim a pergunta
-- "qual regra valia quando este numero foi calculado?" sempre tem
-- resposta, e ela nao depende de ninguem ter lembrado de copiar.
--
-- Os parametros semeados aqui sao SO os que o backlog nomeia por
-- extenso: os 20% de Reserva Legal da Mata Atlantica (US#12) e as tres
-- datas de corte do desmatamento (US#25). O IAE nao recebe parametro
-- nenhum porque a US#04 nao define nenhum -- inventar um seria criar
-- coluna sem consumidor, que a D6 do marco zero proibe.

CREATE TABLE REGRA_CALCULO (
    rec_id         NUMBER        GENERATED ALWAYS AS IDENTITY,
    rec_indicador  VARCHAR2(10)  NOT NULL,
    rec_versao     NUMBER(4)     NOT NULL,
    rec_descricao  VARCHAR2(400) NOT NULL,
    rec_situacao   VARCHAR2(12)  DEFAULT 'RASCUNHO' NOT NULL,
    rec_vigente_de DATE,
    rec_criada_em  TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    usu_id         NUMBER,
    CONSTRAINT pk_regra_calculo PRIMARY KEY (rec_id),
    CONSTRAINT uk_regra_versao  UNIQUE (rec_indicador, rec_versao),
    CONSTRAINT fk_regra_usuario FOREIGN KEY (usu_id) REFERENCES USUARIO (usu_id),
    CONSTRAINT ck_regra_indicador CHECK (rec_indicador IN
        ('IAE','IRL','ICV','IAPP','ISAP','IDESMAT','IFC')),
    CONSTRAINT ck_regra_situacao CHECK (rec_situacao IN
        ('RASCUNHO','VIGENTE','SUBSTITUIDA'))
);

COMMENT ON TABLE REGRA_CALCULO IS 'Uma linha por versao de regra de um indicador. Nunca editada depois de sair de RASCUNHO: o historico sao as proprias versoes.';

-- Uma regra vigente por indicador, garantida pelo banco. Indice sobre
-- expressao porque o Oracle nao tem indice parcial.
CREATE UNIQUE INDEX ux_regra_vigente ON REGRA_CALCULO
    (CASE WHEN rec_situacao = 'VIGENTE' THEN rec_indicador END);

CREATE TABLE PARAMETRO_REGRA (
    par_id        NUMBER        GENERATED ALWAYS AS IDENTITY,
    rec_id        NUMBER        NOT NULL,
    par_chave     VARCHAR2(60)  NOT NULL,
    par_valor     VARCHAR2(200) NOT NULL,
    par_unidade   VARCHAR2(20),
    par_descricao VARCHAR2(400) NOT NULL,
    CONSTRAINT pk_parametro_regra PRIMARY KEY (par_id),
    CONSTRAINT uk_parametro_chave UNIQUE (rec_id, par_chave),
    CONSTRAINT fk_parametro_regra FOREIGN KEY (rec_id) REFERENCES REGRA_CALCULO (rec_id)
);

COMMENT ON COLUMN PARAMETRO_REGRA.par_descricao IS 'O que o parametro quer dizer, em lingua de gente. Vai para a tela e para a memoria de calculo.';

-- As sete regras iniciais, versao 1 e ja vigentes.
INSERT INTO REGRA_CALCULO (rec_indicador, rec_versao, rec_descricao, rec_situacao, rec_vigente_de)
VALUES ('IAE', 1, 'Area do imovel sobreposta a embargos ambientais federais do IBAMA, em hectares e em percentual da area do imovel. A sobreposicao entre embargos conta uma vez so no total.', 'RASCUNHO', DATE '2026-01-01');

INSERT INTO REGRA_CALCULO (rec_indicador, rec_versao, rec_descricao, rec_situacao, rec_vigente_de)
VALUES ('IRL', 1, 'Area de Reserva Legal declarada dividida pela area do imovel, comparada ao minimo exigido para o bioma, com deficit ou excedente em hectares.', 'RASCUNHO', DATE '2026-01-01');

INSERT INTO REGRA_CALCULO (rec_indicador, rec_versao, rec_descricao, rec_situacao, rec_vigente_de)
VALUES ('ICV', 1, 'Area de vegetacao nativa dentro do imovel dividida pela area do imovel, em hectares e em percentual.', 'RASCUNHO', DATE '2026-01-01');

INSERT INTO REGRA_CALCULO (rec_indicador, rec_versao, rec_descricao, rec_situacao, rec_vigente_de)
VALUES ('IAPP', 1, 'Area de APP com vegetacao nativa dividida pela APP total do imovel, com o passivo a recuperar em hectares.', 'RASCUNHO', DATE '2026-01-01');

INSERT INTO REGRA_CALCULO (rec_indicador, rec_versao, rec_descricao, rec_situacao, rec_vigente_de)
VALUES ('ISAP', 1, 'Sobreposicao do imovel com unidades de conservacao, terras indigenas, territorios quilombolas e florestas publicas.', 'RASCUNHO', DATE '2026-01-01');

INSERT INTO REGRA_CALCULO (rec_indicador, rec_versao, rec_descricao, rec_situacao, rec_vigente_de)
VALUES ('IDESMAT', 1, 'Area e percentual do imovel com supressao de vegetacao posterior a cada marco legal.', 'RASCUNHO', DATE '2026-01-01');

INSERT INTO REGRA_CALCULO (rec_indicador, rec_versao, rec_descricao, rec_situacao, rec_vigente_de)
VALUES ('IFC', 1, 'Focos de calor detectados dentro do imovel no periodo, por mil hectares de area do imovel.', 'RASCUNHO', DATE '2026-01-01');

-- Os parametros que o backlog nomeia. Nada alem disso.
INSERT INTO PARAMETRO_REGRA (rec_id, par_chave, par_valor, par_unidade, par_descricao)
SELECT rec_id, 'percentual_minimo_mata_atlantica', '20', 'PERCENTUAL',
       'Minimo de Reserva Legal exigido no bioma Mata Atlantica, conforme a US#12.'
  FROM REGRA_CALCULO WHERE rec_indicador = 'IRL' AND rec_versao = 1;

INSERT INTO PARAMETRO_REGRA (rec_id, par_chave, par_valor, par_unidade, par_descricao)
SELECT rec_id, 'marco_codigo_florestal', '2008-07-22', 'DATA',
       'Primeiro marco de supressao da US#25.'
  FROM REGRA_CALCULO WHERE rec_indicador = 'IDESMAT' AND rec_versao = 1;

INSERT INTO PARAMETRO_REGRA (rec_id, par_chave, par_valor, par_unidade, par_descricao)
SELECT rec_id, 'marco_2019', '2019-07-31', 'DATA',
       'Segundo marco de supressao da US#25.'
  FROM REGRA_CALCULO WHERE rec_indicador = 'IDESMAT' AND rec_versao = 1;

INSERT INTO PARAMETRO_REGRA (rec_id, par_chave, par_valor, par_unidade, par_descricao)
SELECT rec_id, 'marco_2020', '2020-12-31', 'DATA',
       'Terceiro marco de supressao da US#25.'
  FROM REGRA_CALCULO WHERE rec_indicador = 'IDESMAT' AND rec_versao = 1;

-- So agora as regras saem de rascunho. A ordem importa: com os
-- parametros ja dentro, o congelamento do R__5 passa a valer sobre uma
-- regra completa, e nao sobre uma pela metade.
UPDATE REGRA_CALCULO SET rec_situacao = 'VIGENTE'
 WHERE rec_versao = 1 AND rec_situacao = 'RASCUNHO';

COMMIT;
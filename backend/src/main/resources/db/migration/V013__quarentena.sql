-- =====================================================================
-- V013 - Quarentena: o registro reprovado e o motivo
--
-- US#08. Nasce junto do escritor (RegistroDaQuarentena) e do leitor
-- (QuarentenaService), como a D6 do marco zero exige.
-- =====================================================================

CREATE TABLE QUARENTENA (
    qua_id           NUMBER        GENERATED ALWAYS AS IDENTITY,
    exe_id           NUMBER        NOT NULL,
    arq_id           NUMBER        NOT NULL,
    qua_camada       VARCHAR2(100),
    qua_linha        NUMBER(12),
    qua_regra        VARCHAR2(40)  NOT NULL,
    qua_campo        VARCHAR2(60),
    qua_valor        VARCHAR2(500),
    qua_motivo       VARCHAR2(500) NOT NULL,
    qua_diagnostico  VARCHAR2(300),
    qua_registro     CLOB,
    qua_detectado_em TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,

    CONSTRAINT pk_quarentena PRIMARY KEY (qua_id),
    CONSTRAINT fk_qua_execucao FOREIGN KEY (exe_id) REFERENCES EXECUCAO_PIPELINE (exe_id),
    CONSTRAINT fk_qua_arquivo  FOREIGN KEY (arq_id) REFERENCES ARQUIVO_BRUTO (arq_id),

    CONSTRAINT ck_qua_registro_json CHECK (qua_registro IS NULL OR qua_registro IS JSON),
    CONSTRAINT ck_qua_linha CHECK (qua_linha IS NULL OR qua_linha >= 1)
);

-- Sem CHECK na lista de regras, ao contrario dos outros dominios deste
-- banco. O motivo e que esta lista cresce a cada formato e a cada fonte
-- nova, e exigir migracao por regra transformaria a migracao em
-- burocracia sem ganho. O dominio fechado fica no enum RegraDeValidacao,
-- que e quem escreve e quem le a coluna.

-- Dois indices porque a tabela e consultada por dois caminhos: a tela do
-- acervo pergunta pelo arquivo, e a tela da rodada pergunta pela
-- execucao. Nenhuma UNIQUE cobre estas colunas, entao nao ha o
-- ORA-01408 que derrubou a V010.
CREATE INDEX ix_qua_arquivo  ON QUARENTENA (arq_id, qua_camada);
CREATE INDEX ix_qua_execucao ON QUARENTENA (exe_id, qua_regra);

COMMENT ON TABLE  QUARENTENA IS 'Um registro por reprovacao na validacao. Guarda o motivo em lingua de gente, nunca campo sensivel.';
COMMENT ON COLUMN QUARENTENA.qua_registro IS 'O registro reprovado em JSON, JA SEM os campos listados em camposSensiveis do tipo. CPF e nome do embargado nao entram aqui.';
COMMENT ON COLUMN QUARENTENA.qua_diagnostico IS 'Hipotese do que aconteceu, quando ha uma: "latitude e longitude parecem trocadas". Nunca corrige o dado.';
COMMENT ON COLUMN QUARENTENA.qua_regra IS 'Codigo da regra violada. Dominio no enum RegraDeValidacao.';
COMMENT ON COLUMN QUARENTENA.qua_linha IS 'Numero do registro dentro da camada, comecando em 1.';


-- O ha_total do CNUC e area em hectares escrita no formato brasileiro:
-- "3.000" sao tres mil. Sem declarar isso, o validador acusaria
-- ambiguidade em toda linha da fonte -- e estaria certo, porque a
-- duvida existe. Declarar resolve.
UPDATE TIPO_CONJUNTO
   SET tip_esquema = REPLACE(tip_esquema,
         '{"nome":"ha_total","tipo":"NUMERO_EM_TEXTO","obrigatorio":true,"minimo":0,"unidade":"HECTARE"',
         '{"nome":"ha_total","tipo":"NUMERO_EM_TEXTO","obrigatorio":true,"minimo":0,"formato":"NUMERO_BR","unidade":"HECTARE"')
 WHERE tip_codigo = 'AREA_PROTEGIDA';

-- =====================================================================
-- V010 - Contrato de etapa: a rodada e o estado dela no banco
--
-- Decisao D5 do marco zero, literal: "cada etapa e uma chamada
-- independente, le suas entradas do banco pelo identificador da rodada,
-- grava no banco tudo que a etapa seguinte vai precisar antes de
-- responder, e idempotente, e pode ser reexecutada sozinha."
--
-- No projeto anterior o estado entre etapas vivia em memoria do
-- processo. Reiniciar a aplicacao no meio de uma carga perdia a rodada,
-- e ninguem sabia dizer onde ela tinha parado. Aqui nao existe estado
-- fora destas duas tabelas.
-- =====================================================================

CREATE TABLE EXECUCAO_PIPELINE (
    exe_id           NUMBER       GENERATED ALWAYS AS IDENTITY,
    exe_rodada       VARCHAR2(60) NOT NULL,
    con_id           NUMBER       NOT NULL,
    arq_id           NUMBER       NOT NULL,
    usu_id           NUMBER       NOT NULL,
    exe_aberta_em    TIMESTAMP    DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    exe_encerrada_em TIMESTAMP,

    CONSTRAINT pk_execucao_pipeline PRIMARY KEY (exe_id),

    -- O identificador da rodada e deterministico: georural-c<con>-a<arq>.
    -- Pedir processamento duas vezes para o mesmo arquivo nao abre duas
    -- rodadas -- encontra a mesma. E o que torna a abertura idempotente.
    CONSTRAINT uk_exe_rodada   UNIQUE (exe_rodada),
    CONSTRAINT uk_exe_con_arq  UNIQUE (con_id, arq_id),

    CONSTRAINT fk_exe_conjunto FOREIGN KEY (con_id) REFERENCES CONJUNTO_DADOS (con_id),
    CONSTRAINT fk_exe_arquivo  FOREIGN KEY (arq_id) REFERENCES ARQUIVO_BRUTO (arq_id),
    CONSTRAINT fk_exe_usuario  FOREIGN KEY (usu_id) REFERENCES USUARIO (usu_id)
);

-- No maximo uma rodada ABERTA por conjunto, e quem garante e o banco,
-- nao a aplicacao. O indice e sobre uma expressao que so tem valor
-- enquanto a rodada esta aberta: ao encerrar, a expressao vira NULL e a
-- linha sai do indice, liberando o conjunto.
--
-- Trava em codigo nao sobrevive a duas instancias da aplicacao, e o
-- Airflow pode disparar a mesma carga duas vezes.
CREATE UNIQUE INDEX ux_exe_aberta_por_conjunto
    ON EXECUCAO_PIPELINE (CASE WHEN exe_encerrada_em IS NULL THEN con_id END);

COMMENT ON TABLE  EXECUCAO_PIPELINE IS 'Uma rodada de processamento de um arquivo de um conjunto.';
COMMENT ON COLUMN EXECUCAO_PIPELINE.exe_rodada IS 'Identificador deterministico da rodada: georural-c<conjunto>-a<arquivo>.';
COMMENT ON COLUMN EXECUCAO_PIPELINE.exe_encerrada_em IS 'Nulo enquanto aberta. Encerrar libera o conjunto para a rodada seguinte.';


CREATE TABLE ETAPA_EXECUCAO (
    eta_id           NUMBER       GENERATED ALWAYS AS IDENTITY,
    exe_id           NUMBER       NOT NULL,
    eta_nome         VARCHAR2(20) NOT NULL,
    eta_tentativa    NUMBER(4)    NOT NULL,
    eta_situacao     VARCHAR2(14) NOT NULL,
    eta_mensagem     VARCHAR2(400),
    eta_resultado    CLOB,
    eta_iniciada_em  TIMESTAMP    DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
    eta_encerrada_em TIMESTAMP,

    CONSTRAINT pk_etapa_execucao PRIMARY KEY (eta_id),
    CONSTRAINT fk_eta_execucao FOREIGN KEY (exe_id) REFERENCES EXECUCAO_PIPELINE (exe_id),

    -- Uma linha por TENTATIVA, nao por etapa. Reexecutar nao apaga a
    -- tentativa que falhou: o estado atual da etapa e a tentativa de
    -- maior numero, e o historico fica. Mesma razao pela qual a zona do
    -- arquivo e a ultima movimentacao e nao uma coluna.
    CONSTRAINT uk_eta_tentativa UNIQUE (exe_id, eta_nome, eta_tentativa),

    CONSTRAINT ck_eta_nome CHECK (
        eta_nome IN ('INGESTAO', 'VALIDACAO', 'TRATAMENTO', 'CALCULO', 'PUBLICACAO')),
    CONSTRAINT ck_eta_situacao CHECK (
        eta_situacao IN ('EM_ANDAMENTO', 'CONCLUIDA', 'COM_RESSALVA', 'FALHOU')),
    CONSTRAINT ck_eta_tentativa CHECK (eta_tentativa >= 1),
    CONSTRAINT ck_eta_resultado_json CHECK (eta_resultado IS NULL OR eta_resultado IS JSON),

    -- Situacao e instante de encerramento nao podem divergir. Sem isto,
    -- uma etapa CONCLUIDA sem encerrada_em -- ou EM_ANDAMENTO com ela
    -- preenchida -- passaria, e nenhum relatorio bateria depois.
    CONSTRAINT ck_eta_encerrada CHECK (
        (eta_situacao = 'EM_ANDAMENTO' AND eta_encerrada_em IS NULL)
        OR (eta_situacao <> 'EM_ANDAMENTO' AND eta_encerrada_em IS NOT NULL))
);

COMMENT ON TABLE  ETAPA_EXECUCAO IS 'Uma tentativa de uma etapa dentro de uma rodada. O estado atual e a tentativa de maior numero.';
COMMENT ON COLUMN ETAPA_EXECUCAO.eta_resultado IS 'JSON com tudo que a etapa seguinte precisa. E por aqui que o estado passa entre etapas, nunca por memoria.';
COMMENT ON COLUMN ETAPA_EXECUCAO.eta_situacao IS 'EM_ANDAMENTO, CONCLUIDA, COM_RESSALVA ou FALHOU. Sem outros estados.';

-- Sem indice proprio aqui: a constraint uk_eta_tentativa ja cria um
-- indice unico em (exe_id, eta_nome, eta_tentativa), nessa ordem, e ele
-- atende as duas consultas da etapa -- a tentativa mais alta de uma
-- etapa e a lista de tentativas de uma rodada. Indice repetido sobre as
-- mesmas colunas o Oracle recusa com ORA-01408.

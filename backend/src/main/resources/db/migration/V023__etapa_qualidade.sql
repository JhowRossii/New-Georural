-- US#10: "etapas encadeadas no Airflow (recebimento, validacao,
-- tratamento, calculo, QUALIDADE e publicacao)".
--
-- Sao SEIS etapas no backlog e o enum tinha cinco: a qualidade era
-- funcao chamada dentro do publicar, nao etapa do pipeline. Sem ela
-- como etapa nao ha onde registrar "a qualidade rodou, deu isto, nesta
-- tentativa" -- que e metade do que a US pede.
--
-- Em migracao que muda dominio, a trava sai ANTES de qualquer dado
-- novo caber nela.
ALTER TABLE ETAPA_EXECUCAO DROP CONSTRAINT ck_eta_nome;

ALTER TABLE ETAPA_EXECUCAO ADD CONSTRAINT ck_eta_nome CHECK (
    eta_nome IN ('INGESTAO', 'VALIDACAO', 'TRATAMENTO', 'CALCULO', 'QUALIDADE', 'PUBLICACAO'));
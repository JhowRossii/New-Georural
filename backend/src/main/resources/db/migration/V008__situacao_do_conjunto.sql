-- =====================================================================
-- V008 - Situacao do conjunto: dois estados, sem fluxo de aprovacao
--
-- A US#06 nao pede aprovacao. Quem cadastra entrega o conjunto pronto
-- para uso, e o controle sobre o que foi feito e a trilha de auditoria,
-- nao um revezamento de revisao. Os estados RASCUNHO, EM_VALIDACAO e
-- PUBLICADO vieram de um fluxo operador-gestor que nao existe no
-- produto.
--
-- "Em validacao" continua existindo, mas e estado do DADO, produzido
-- pela etapa de validacao do pipeline (US#08). Manter esse nome aqui
-- era usar a mesma palavra para duas coisas diferentes: o estado do
-- cadastro e o estado da carga.
-- =====================================================================

-- A trava sai primeiro. O CHECK que esta no banco so aceita os quatro
-- valores antigos, entao gravar 'ATIVO' antes de solta-la e ORA-02290 --
-- e foi exatamente isso que derrubou a primeira tentativa desta
-- migracao.
ALTER TABLE CONJUNTO_DADOS DROP CONSTRAINT ck_con_situacao;

UPDATE CONJUNTO_DADOS
   SET con_situacao = 'ATIVO'
 WHERE con_situacao <> 'ARQUIVADO';

ALTER TABLE CONJUNTO_DADOS MODIFY (con_situacao DEFAULT 'ATIVO');

ALTER TABLE CONJUNTO_DADOS ADD CONSTRAINT ck_con_situacao
    CHECK (con_situacao IN ('ATIVO', 'ARQUIVADO'));

COMMENT ON COLUMN CONJUNTO_DADOS.con_situacao IS
    'ATIVO = vale para ingestao. ARQUIVADO = aposentado, com cadastro e historico preservados.';

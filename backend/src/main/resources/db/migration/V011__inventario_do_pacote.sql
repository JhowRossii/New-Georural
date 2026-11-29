-- =====================================================================
-- V011 - Inventario do pacote: o que vem dentro do arquivo recebido
--
-- US#02.4. O pacote do SICAR e um zip com zip dentro, e sem saber o que
-- tem la a validacao da US#08 nao tem o que validar -- e a tela do
-- acervo nao consegue dizer ao usuario o que ele enviou.
--
-- Nao guarda conteudo, so a lista. O conteudo continua sendo um objeto
-- so, intocado, na zona bruta.
-- =====================================================================

CREATE TABLE ITEM_DO_PACOTE (
    itp_id            NUMBER        GENERATED ALWAYS AS IDENTITY,
    arq_id            NUMBER        NOT NULL,
    itp_caminho       VARCHAR2(700) NOT NULL,
    itp_nivel         NUMBER(2)     NOT NULL,
    itp_formato       VARCHAR2(20),
    itp_tamanho_bytes NUMBER(19),
    itp_registrado_em TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,

    CONSTRAINT pk_item_do_pacote PRIMARY KEY (itp_id),
    CONSTRAINT fk_itp_arquivo FOREIGN KEY (arq_id) REFERENCES ARQUIVO_BRUTO (arq_id),

    -- Garante que reinventariar o mesmo arquivo nao duplica linha, e
    -- serve de indice para a consulta por arquivo. Nao existe CREATE
    -- INDEX separado aqui de proposito: indice sobre a mesma lista de
    -- colunas o Oracle recusa com ORA-01408.
    CONSTRAINT uk_itp_arq_caminho UNIQUE (arq_id, itp_caminho),

    -- Tres niveis: o pacote, o zip de dentro, e o zip de dentro dele.
    -- Mais que isso nenhuma fonte usa, e sem teto um zip apontando para
    -- si mesmo nao termina nunca.
    CONSTRAINT ck_itp_nivel CHECK (itp_nivel BETWEEN 1 AND 3),
    CONSTRAINT ck_itp_tamanho CHECK (itp_tamanho_bytes IS NULL OR itp_tamanho_bytes >= 0)
);

COMMENT ON TABLE  ITEM_DO_PACOTE IS 'Um registro por arquivo encontrado dentro de um pacote recebido. Diretorios nao entram.';
COMMENT ON COLUMN ITEM_DO_PACOTE.itp_caminho IS 'Caminho dentro do pacote, com os niveis separados por barra, incluindo o nome do zip intermediario.';
COMMENT ON COLUMN ITEM_DO_PACOTE.itp_nivel IS '1 = direto no pacote recebido; 2 = dentro de um zip interno; 3 = um nivel abaixo disso.';
COMMENT ON COLUMN ITEM_DO_PACOTE.itp_formato IS 'Extensao em maiusculas, quando existe. E o que liga o item aos formatos declarados no tipo do conjunto.';
COMMENT ON COLUMN ITEM_DO_PACOTE.itp_tamanho_bytes IS 'Tamanho descomprimido declarado pelo zip. Nulo quando o zip nao declara.';

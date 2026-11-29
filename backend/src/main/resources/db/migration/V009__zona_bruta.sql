-- =====================================================================
-- V009 - Zona bruta: o acervo dos arquivos como eles chegaram
--
-- US#07: "todo arquivo recebido seja guardado exatamente como chegou, com
-- uma impressao digital (hash) e o registro de quem enviou, quando e para
-- qual conjunto, para poder provar que o dado usado em um calculo e
-- identico ao que foi recebido."
--
-- Entra junto a parte da US#33 que precisa nascer agora: o evento de
-- passagem de zona. Trajetoria nao se reconstroi depois -- ou a passagem
-- e registrada no momento em que acontece, ou ela nao existe. E a mesma
-- razao pela qual a auditoria foi gravada desde a US#06.
-- =====================================================================

CREATE TABLE ARQUIVO_BRUTO (
    arq_id            NUMBER        GENERATED ALWAYS AS IDENTITY,
    con_id            NUMBER        NOT NULL,
    usu_id            NUMBER        NOT NULL,
    arq_nome_original VARCHAR2(260) NOT NULL,
    arq_hash          CHAR(64)      NOT NULL,
    arq_tamanho_bytes NUMBER(19)    NOT NULL,
    arq_tipo_conteudo VARCHAR2(120),
    arq_competencia   VARCHAR2(7)   NOT NULL,
    arq_chave_objeto  VARCHAR2(500) NOT NULL,
    arq_recebido_em   TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,

    CONSTRAINT pk_arquivo_bruto PRIMARY KEY (arq_id),
    CONSTRAINT fk_arq_conjunto FOREIGN KEY (con_id) REFERENCES CONJUNTO_DADOS (con_id),
    CONSTRAINT fk_arq_usuario  FOREIGN KEY (usu_id) REFERENCES USUARIO (usu_id),

    -- A identidade de um arquivo. Mesmo conjunto, mesma competencia e os
    -- mesmos bytes sao o mesmo arquivo, mandado duas vezes. Dois CAR
    -- diferentes tem hash diferente e entram os dois.
    CONSTRAINT uk_arq_con_comp_hash UNIQUE (con_id, arq_competencia, arq_hash),

    CONSTRAINT ck_arq_competencia CHECK (REGEXP_LIKE(arq_competencia, '^[0-9]{4}(-(0[1-9]|1[0-2]))?$')),
    CONSTRAINT ck_arq_hash        CHECK (REGEXP_LIKE(arq_hash, '^[0-9a-f]{64}$')),
    CONSTRAINT ck_arq_tamanho     CHECK (arq_tamanho_bytes > 0)
);

COMMENT ON TABLE  ARQUIVO_BRUTO IS 'Um registro por arquivo recebido, apontando para o objeto guardado na zona bruta.';
COMMENT ON COLUMN ARQUIVO_BRUTO.arq_hash IS 'SHA-256 do conteudo, em hexadecimal minusculo. E a prova de identidade do arquivo.';
COMMENT ON COLUMN ARQUIVO_BRUTO.arq_competencia IS 'Periodo a que o dado se refere: AAAA ou AAAA-MM. Nao e a data de envio.';
COMMENT ON COLUMN ARQUIVO_BRUTO.arq_chave_objeto IS 'Caminho do objeto dentro do bucket da zona bruta.';
COMMENT ON COLUMN ARQUIVO_BRUTO.usu_id IS 'Quem enviou. Conta de maquina e responsavel como qualquer pessoa.';

CREATE INDEX ix_arq_conjunto ON ARQUIVO_BRUTO (con_id, arq_recebido_em);


CREATE TABLE MOVIMENTACAO_ZONA (
    mov_id          NUMBER        GENERATED ALWAYS AS IDENTITY,
    arq_id          NUMBER        NOT NULL,
    usu_id          NUMBER        NOT NULL,
    mov_zona        VARCHAR2(12)  NOT NULL,
    mov_detalhe     VARCHAR2(400),
    mov_ocorrido_em TIMESTAMP     DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,

    CONSTRAINT pk_movimentacao_zona PRIMARY KEY (mov_id),
    CONSTRAINT fk_mov_arquivo FOREIGN KEY (arq_id) REFERENCES ARQUIVO_BRUTO (arq_id),
    CONSTRAINT fk_mov_usuario FOREIGN KEY (usu_id) REFERENCES USUARIO (usu_id),
    CONSTRAINT ck_mov_zona    CHECK (mov_zona IN ('BRUTA','QUARENTENA','TRATADA','PUBLICADA'))
);

COMMENT ON TABLE  MOVIMENTACAO_ZONA IS 'Uma linha por chegada de um arquivo a uma zona do data lake. A trajetoria e a sequencia dessas linhas.';
COMMENT ON COLUMN MOVIMENTACAO_ZONA.mov_zona IS 'Zona em que o arquivo chegou. A zona de origem e a da linha anterior do mesmo arquivo.';
COMMENT ON COLUMN MOVIMENTACAO_ZONA.mov_detalhe IS 'O que aconteceu nessa passagem, em linguagem de gente.';

CREATE INDEX ix_mov_arquivo ON MOVIMENTACAO_ZONA (arq_id, mov_ocorrido_em);

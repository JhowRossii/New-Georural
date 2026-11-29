-- =====================================================================
-- V007 - Contexto da requisicao na auditoria exige que sejam informados.
-- =====================================================================

ALTER TABLE AUDITORIA ADD (
    aud_rota       VARCHAR2(200),
    aud_resultado  NUMBER(3),
    aud_correlacao VARCHAR2(20)
);

COMMENT ON COLUMN AUDITORIA.aud_rota IS 'Metodo e caminho da requisicao, sem query string.';
COMMENT ON COLUMN AUDITORIA.aud_resultado IS 'Codigo HTTP devolvido. 2xx concluiu, 4xx foi barrada.';
COMMENT ON COLUMN AUDITORIA.aud_correlacao IS 'Mesmo codigo que aparece no log e na tela do usuario.';

CREATE INDEX ix_auditoria_correlacao ON AUDITORIA (aud_correlacao);


-- As duas tabelas estao vazias: foram criadas na V003 e nenhum codigo
-- escreveu nelas ate aqui.
ALTER TABLE FONTE_DO_DADO  MODIFY (fon_sigla     NOT NULL);
ALTER TABLE FONTE_DO_DADO  MODIFY (fon_esfera    NOT NULL);
ALTER TABLE CONJUNTO_DADOS MODIFY (con_cobertura NOT NULL);


-- Cobertura e formato da API eram texto livre. Fechar o dominio no
-- banco evita que uma carga futura grave "Brasil", "BRASIL" e
-- "Nacional" como se fossem coisas diferentes.
ALTER TABLE CONJUNTO_DADOS ADD CONSTRAINT ck_con_cobertura
    CHECK (con_cobertura IN ('NACIONAL','ESTADUAL','MUNICIPAL'));

ALTER TABLE CONJUNTO_DADOS ADD CONSTRAINT ck_con_api_formato
    CHECK (con_api_formato IS NULL OR con_api_formato IN ('GEOJSON','JSON','CSV','WFS'));

-- Conjunto que diz entrar por API e nao tem endereco e cadastro
-- quebrado: a varredura vai procurar um endereco que nao existe, as
-- cinco da manha, sem ninguem olhando. E conjunto so de upload com
-- endereco guardado e dado orfao, que um dia alguem le achando que
-- vale. As duas situacoes passam a ser impossiveis de gravar.
ALTER TABLE CONJUNTO_DADOS ADD CONSTRAINT ck_con_entrada_coerente CHECK (
    (con_forma_entrada = 'UPLOAD'
         AND con_api_endpoint IS NULL
         AND con_api_formato  IS NULL)
    OR
    (con_forma_entrada IN ('API','AMBOS')
         AND con_api_endpoint IS NOT NULL
         AND con_api_formato  IS NOT NULL)
);

-- A imutabilidade da versao publicada (US#15), garantida pelo banco.
--
-- "Publicar os resultados como uma versao que nao pode mais ser
-- alterada, para garantir que o numero divulgado seja sempre o mesmo."
-- Promessa dessas nao se cumpre com disciplina de quem escreve o
-- UPDATE: se o caminho existir, um dia alguem usa.
--
-- Depois de publicada: nem a versao, nem os resultados, nem os detalhes
-- aceitam INSERT, UPDATE ou DELETE. A unica saida e calcular uma versao
-- nova, que e exatamente o que o backlog quer.

CREATE OR REPLACE TRIGGER trg_versao_imutavel
BEFORE UPDATE OR DELETE ON VERSAO_RESULTADO
FOR EACH ROW
BEGIN
    IF :OLD.ver_situacao = 'PUBLICADA' THEN
        RAISE_APPLICATION_ERROR(-20056,
            'A versao ' || :OLD.ver_id || ' do ' || :OLD.ver_indicador ||
            ' esta publicada e nao pode mais ser alterada nem apagada. Calcule uma versao nova.');
    END IF;
END;
/

CREATE OR REPLACE TRIGGER trg_resultado_imutavel
BEFORE INSERT OR UPDATE OR DELETE ON RESULTADO_INDICADOR
FOR EACH ROW
DECLARE
    v_situacao VARCHAR2(12);
    v_ver      NUMBER := NVL(:NEW.ver_id, :OLD.ver_id);
BEGIN
    SELECT ver_situacao INTO v_situacao FROM VERSAO_RESULTADO WHERE ver_id = v_ver;
    IF v_situacao = 'PUBLICADA' THEN
        RAISE_APPLICATION_ERROR(-20057,
            'A versao ' || v_ver || ' esta publicada: seus resultados estao congelados.');
    END IF;
END;
/

CREATE OR REPLACE TRIGGER trg_detalhe_imutavel
BEFORE INSERT OR UPDATE OR DELETE ON RESULTADO_DETALHE
FOR EACH ROW
DECLARE
    v_situacao VARCHAR2(12);
    v_rin      NUMBER := NVL(:NEW.rin_id, :OLD.rin_id);
BEGIN
    SELECT v.ver_situacao INTO v_situacao
      FROM VERSAO_RESULTADO v
      JOIN RESULTADO_INDICADOR r ON r.ver_id = v.ver_id
     WHERE r.rin_id = v_rin;
    IF v_situacao = 'PUBLICADA' THEN
        RAISE_APPLICATION_ERROR(-20058,
            'A versao esta publicada: o detalhe dos resultados esta congelado.');
    END IF;
END;
/
-- A imutabilidade da regra, garantida pelo banco e nao por disciplina.
--
-- Regra fora de RASCUNHO nao se altera e nao se apaga: mudanca cria
-- versao nova. Sem isto, "qual regra valia quando este numero foi
-- calculado?" vira pergunta sem resposta no dia em que alguem editar um
-- parametro para corrigir um valor.
--
-- A unica alteracao permitida e a troca de situacao -- RASCUNHO vira
-- VIGENTE, VIGENTE vira SUBSTITUIDA -- porque e assim que a nova versao
-- entra no lugar da velha.

CREATE OR REPLACE TRIGGER trg_regra_imutavel
BEFORE UPDATE OR DELETE ON REGRA_CALCULO
FOR EACH ROW
BEGIN
    IF DELETING THEN
        IF :OLD.rec_situacao <> 'RASCUNHO' THEN
            RAISE_APPLICATION_ERROR(-20041,
                'A regra ' || :OLD.rec_indicador || ' v' || :OLD.rec_versao ||
                ' ja saiu de rascunho e nao pode ser apagada. Crie uma versao nova.');
        END IF;
        RETURN;
    END IF;

    IF :OLD.rec_situacao <> 'RASCUNHO'
       AND (:NEW.rec_indicador <> :OLD.rec_indicador
            OR :NEW.rec_versao <> :OLD.rec_versao
            OR :NEW.rec_descricao <> :OLD.rec_descricao
            OR NVL(:NEW.rec_vigente_de, DATE '0001-01-01')
               <> NVL(:OLD.rec_vigente_de, DATE '0001-01-01')) THEN
        RAISE_APPLICATION_ERROR(-20042,
            'A regra ' || :OLD.rec_indicador || ' v' || :OLD.rec_versao ||
            ' ja saiu de rascunho: so a situacao pode mudar. Crie uma versao nova.');
    END IF;
END;
/

CREATE OR REPLACE TRIGGER trg_parametro_imutavel
BEFORE INSERT OR UPDATE OR DELETE ON PARAMETRO_REGRA
FOR EACH ROW
DECLARE
    v_situacao VARCHAR2(12);
    v_rec      NUMBER := NVL(:NEW.rec_id, :OLD.rec_id);
BEGIN
    SELECT rec_situacao INTO v_situacao FROM REGRA_CALCULO WHERE rec_id = v_rec;
    IF v_situacao <> 'RASCUNHO' THEN
        RAISE_APPLICATION_ERROR(-20043,
            'Os parametros desta regra estao congelados porque ela saiu de rascunho. ' ||
            'Crie uma versao nova da regra para mudar parametro.');
    END IF;
END;
/
-- US#04 (IAE) e US#15 (qualidade e publicacao).
--
-- A regra que governa o IAE e a licao mais cara do projeto anterior:
-- MEDE-SE com a camada dissolvida e LISTA-SE com as feicoes. A area
-- sobreposta sai da intersecao do imovel com o dissolvido, para
-- sobreposicao entre embargos nao contar duas vezes; a lista de quais
-- embargos atingem o imovel sai feicao por feicao, cada uma com a sua
-- propria area.
--
-- Consequencia que a tela vai mostrar e que NAO e erro: a soma das
-- areas da lista pode passar de rin_valor_ha. No total a sobreposicao
-- conta uma vez; na lista, uma vez em cada embargo.

CREATE OR REPLACE PACKAGE PKG_CALCULO AS

    FUNCTION calcular_iae(
        p_exe_imovel     NUMBER,
        p_camada_imovel  VARCHAR2,
        p_exe_embargo    NUMBER,
        p_camada_embargo VARCHAR2,
        p_competencia    VARCHAR2,
        p_usu_id         NUMBER
    ) RETURN NUMBER;

    FUNCTION hash_da_versao(p_ver_id NUMBER) RETURN VARCHAR2;
    FUNCTION qualidade(p_ver_id NUMBER) RETURN VARCHAR2;
    PROCEDURE publicar(p_ver_id NUMBER, p_usu_id NUMBER);

END PKG_CALCULO;
/

CREATE OR REPLACE PACKAGE BODY PKG_CALCULO AS

    -- O STANDARD_HASH deste banco NAO aceita CLOB: conferido, da
    -- ORA-00902. Por isso o hash e encadeado -- cada linha e misturada
    -- ao hash das anteriores, em ordem deterministica. A propriedade
    -- que interessa e a mesma: mudou uma linha, muda o hash final.
    --
    -- E vem dentro de SELECT ... FROM DUAL porque o STANDARD_HASH e
    -- funcao de SQL, nao de PL/SQL: chamada direta da PLS-00201 e
    -- deixa o BODY INVALID, com o Flyway reportando sucesso.
    FUNCTION hash_da_versao(p_ver_id NUMBER) RETURN VARCHAR2 IS
        v_hash VARCHAR2(64) := 'GEORURAL';
    BEGIN
        FOR r IN (SELECT v.ver_indicador || '|' || v.rec_id || '|' || v.ver_competencia AS linha
                    FROM VERSAO_RESULTADO v WHERE v.ver_id = p_ver_id) LOOP
            SELECT RAWTOHEX(STANDARD_HASH(v_hash || r.linha, 'SHA256'))
              INTO v_hash FROM DUAL;
        END LOOP;

        FOR r IN (SELECT vin_papel || '|' || exe_id || '|' || vin_camada || '|' || vin_feicoes AS linha
                    FROM VERSAO_INSUMO WHERE ver_id = p_ver_id
                   ORDER BY vin_papel) LOOP
            SELECT RAWTOHEX(STANDARD_HASH(v_hash || r.linha, 'SHA256'))
              INTO v_hash FROM DUAL;
        END LOOP;

        FOR r IN (SELECT p.par_chave || '=' || p.par_valor AS linha
                    FROM PARAMETRO_REGRA p
                    JOIN VERSAO_RESULTADO v ON v.rec_id = p.rec_id
                   WHERE v.ver_id = p_ver_id
                   ORDER BY p.par_chave) LOOP
            SELECT RAWTOHEX(STANDARD_HASH(v_hash || r.linha, 'SHA256'))
              INTO v_hash FROM DUAL;
        END LOOP;

        FOR r IN (SELECT NVL(rin_identificador, '-') || '|'
                      || TO_CHAR(rin_valor_ha,  'FM99999999990.0000') || '|'
                      || TO_CHAR(rin_valor_pct, 'FM99999999990.0000') || '|'
                      || rin_ocorrencias AS linha
                    FROM RESULTADO_INDICADOR WHERE ver_id = p_ver_id
                   ORDER BY NVL(rin_identificador, '-'), rin_id) LOOP
            SELECT RAWTOHEX(STANDARD_HASH(v_hash || r.linha, 'SHA256'))
              INTO v_hash FROM DUAL;
        END LOOP;

        RETURN v_hash;
    END hash_da_versao;

    FUNCTION calcular_iae(
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2,
        p_exe_embargo NUMBER, p_camada_embargo VARCHAR2,
        p_competencia VARCHAR2, p_usu_id NUMBER
    ) RETURN NUMBER IS
        v_rec      NUMBER;
        v_emb      SDO_GEOMETRY;
        v_ver      NUMBER;
        v_rin      NUMBER;
        v_imoveis  NUMBER;
        v_embargos NUMBER;
        v_area     NUMBER;
        v_pct      NUMBER;
        v_quantos  NUMBER;
        v_hash     VARCHAR2(64);
    BEGIN
        BEGIN
            SELECT rec_id INTO v_rec FROM REGRA_CALCULO
             WHERE rec_indicador = 'IAE' AND rec_situacao = 'VIGENTE';
        EXCEPTION WHEN NO_DATA_FOUND THEN
            RAISE_APPLICATION_ERROR(-20051,
                'Nao ha regra vigente para o IAE. Cadastre e promova uma antes de calcular.');
        END;

        BEGIN
            SELECT cdi_geom INTO v_emb FROM CAMADA_DISSOLVIDA
             WHERE exe_id = p_exe_embargo AND cdi_camada = p_camada_embargo;
        EXCEPTION WHEN NO_DATA_FOUND THEN
            RAISE_APPLICATION_ERROR(-20052,
                'A execucao ' || p_exe_embargo || ' nao tem a camada "' || p_camada_embargo ||
                '" dissolvida. O IAE mede contra o dissolvido para nao contar sobreposicao duas vezes.');
        END;

        SELECT COUNT(*) INTO v_imoveis FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel AND fet_area_ha > 0;
        IF v_imoveis = 0 THEN
            RAISE_APPLICATION_ERROR(-20053,
                'A execucao ' || p_exe_imovel || ' nao tem feicao de area positiva na camada "' ||
                p_camada_imovel || '".');
        END IF;

        SELECT cdi_feicoes INTO v_embargos FROM CAMADA_DISSOLVIDA
         WHERE exe_id = p_exe_embargo AND cdi_camada = p_camada_embargo;

        INSERT INTO VERSAO_RESULTADO (ver_indicador, rec_id, ver_competencia, usu_id)
        VALUES ('IAE', v_rec, p_competencia, p_usu_id)
        RETURNING ver_id INTO v_ver;

        INSERT INTO VERSAO_INSUMO (ver_id, exe_id, vin_papel, vin_camada, vin_feicoes)
        VALUES (v_ver, p_exe_imovel, 'IMOVEL', p_camada_imovel, v_imoveis);

        INSERT INTO VERSAO_INSUMO (ver_id, exe_id, vin_papel, vin_camada, vin_feicoes)
        VALUES (v_ver, p_exe_embargo, 'EMBARGO', p_camada_embargo, v_embargos);

        FOR imovel IN (SELECT fet_id, fet_identificador, fet_geom, fet_area_ha
                         FROM FEICAO_TRATADA
                        WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel
                          AND fet_area_ha > 0
                        ORDER BY fet_id) LOOP

            v_area := ROUND(PKG_GEO.area_intersecao_ha(imovel.fet_geom, v_emb), 4);
            v_pct  := ROUND(v_area / imovel.fet_area_ha * 100, 4);

            INSERT INTO RESULTADO_INDICADOR
                (ver_id, fet_id, rin_identificador, rin_area_base_ha, rin_valor_ha, rin_valor_pct)
            VALUES
                (v_ver, imovel.fet_id, imovel.fet_identificador,
                 ROUND(imovel.fet_area_ha, 4), v_area, v_pct)
            RETURNING rin_id INTO v_rin;

            v_quantos := 0;
            IF v_area > 0 THEN
                -- Aqui a identidade e preservada: um por um, com a
                -- area de cada embargo, e nao so a contagem.
                FOR embargo IN (SELECT fet_identificador, fet_geom
                                  FROM FEICAO_TRATADA
                                 WHERE exe_id = p_exe_embargo
                                   AND fet_camada = p_camada_embargo
                                   AND SDO_ANYINTERACT(fet_geom, imovel.fet_geom) = 'TRUE'
                                 ORDER BY fet_id) LOOP

                    DECLARE
                        v_parte NUMBER;
                    BEGIN
                        v_parte := ROUND(
                            PKG_GEO.area_intersecao_ha(embargo.fet_geom, imovel.fet_geom), 4);
                        IF v_parte > 0 THEN
                            INSERT INTO RESULTADO_DETALHE
                                (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                            VALUES
                                (v_rin, 'EMBARGO', embargo.fet_identificador, v_parte,
                                 ROUND(v_parte / imovel.fet_area_ha * 100, 4));
                            v_quantos := v_quantos + 1;
                        END IF;
                    END;
                END LOOP;
            END IF;

            UPDATE RESULTADO_INDICADOR SET rin_ocorrencias = v_quantos WHERE rin_id = v_rin;
        END LOOP;

        -- O hash sai ANTES do UPDATE. Chamado dentro dele, a funcao
        -- leria VERSAO_RESULTADO enquanto o proprio comando a altera, e
        -- o Oracle recusa com ORA-04091, tabela mutante.
        v_hash := hash_da_versao(v_ver);

        UPDATE VERSAO_RESULTADO
           SET ver_registros = v_imoveis,
               ver_hash      = v_hash
         WHERE ver_id = v_ver;

        RETURN v_ver;
    END calcular_iae;

    -- US#15: "conferir a qualidade de uma execucao e, SE ela estiver
    -- aprovada, publicar". Devolve 'OK' ou a lista do que impede.
    FUNCTION qualidade(p_ver_id NUMBER) RETURN VARCHAR2 IS
        v_situacao   VARCHAR2(12);
        v_indicador  VARCHAR2(12);
        v_registros  NUMBER;
        v_hash       VARCHAR2(64);
        v_problemas  VARCHAR2(2000) := '';
        v_conta      NUMBER;
    BEGIN
        BEGIN
            SELECT ver_situacao, ver_indicador, ver_registros, ver_hash
              INTO v_situacao, v_indicador, v_registros, v_hash
              FROM VERSAO_RESULTADO WHERE ver_id = p_ver_id;
        EXCEPTION WHEN NO_DATA_FOUND THEN
            RETURN 'A versao ' || p_ver_id || ' nao existe.';
        END;

        IF v_registros = 0 THEN
            v_problemas := v_problemas || 'A versao nao tem resultado nenhum. ';
        END IF;

        SELECT COUNT(*) INTO v_conta FROM RESULTADO_INDICADOR
         WHERE ver_id = p_ver_id AND rin_area_base_ha <= 0;
        IF v_conta > 0 THEN
            v_problemas := v_problemas || v_conta ||
                ' resultado(s) com area de imovel zero ou negativa. ';
        END IF;

        -- As duas conferencias de faixa valem para indicador que mede
        -- AREA DENTRO do imovel: a parte nunca passa do todo, e o
        -- percentual mora entre 0 e 100.
        --
        -- O IFC nao e desses. Ele e DENSIDADE -- focos por 1.000 ha --
        -- e passa de 100 com facilidade num imovel pequeno com varios
        -- focos. Conferir faixa nele reprovaria numero correto, e uma
        -- versao reprovada nao publica. Por isso a conferencia pergunta
        -- de qual indicador esta falando antes de exigir qualquer coisa.
        IF v_indicador <> 'IFC' THEN
            SELECT COUNT(*) INTO v_conta FROM RESULTADO_INDICADOR
             WHERE ver_id = p_ver_id AND (rin_valor_pct < 0 OR rin_valor_pct > 100.0001);
            IF v_conta > 0 THEN
                v_problemas := v_problemas || v_conta ||
                    ' resultado(s) com percentual fora de 0 a 100. ';
            END IF;

            SELECT COUNT(*) INTO v_conta FROM RESULTADO_INDICADOR
             WHERE ver_id = p_ver_id AND rin_valor_ha > rin_area_base_ha + 0.0001;
            IF v_conta > 0 THEN
                v_problemas := v_problemas || v_conta ||
                    ' resultado(s) com area sobreposta maior que a area do imovel. ';
            END IF;
        END IF;

        -- E o que vale para o IFC: densidade e contagem nao sao
        -- negativas. Faixa superior nao existe aqui, de proposito.
        IF v_indicador = 'IFC' THEN
            SELECT COUNT(*) INTO v_conta FROM RESULTADO_INDICADOR
             WHERE ver_id = p_ver_id
               AND (rin_valor_pct < 0 OR NVL(rin_ocorrencias, 0) < 0);
            IF v_conta > 0 THEN
                v_problemas := v_problemas || v_conta ||
                    ' resultado(s) com densidade ou contagem de focos negativa. ';
            END IF;
        END IF;

        -- Recalcula o hash: se nao bater com o gravado, alguem mexeu no
        -- resultado depois do calculo.
        IF v_hash IS NULL OR v_hash <> hash_da_versao(p_ver_id) THEN
            v_problemas := v_problemas ||
                'O hash gravado nao confere com o recalculado: o resultado mudou depois do calculo. ';
        END IF;

        IF v_situacao = 'PUBLICADA' THEN
            v_problemas := v_problemas || 'A versao ja esta publicada. ';
        END IF;

        RETURN CASE WHEN v_problemas IS NULL OR LENGTH(v_problemas) = 0
                    THEN 'OK' ELSE RTRIM(v_problemas) END;
    END qualidade;

    PROCEDURE publicar(p_ver_id NUMBER, p_usu_id NUMBER) IS
        v_veredito VARCHAR2(2000);
    BEGIN
        v_veredito := qualidade(p_ver_id);
        IF v_veredito <> 'OK' THEN
            RAISE_APPLICATION_ERROR(-20055,
                'A versao nao passou na conferencia de qualidade: ' || v_veredito);
        END IF;

        UPDATE VERSAO_RESULTADO
           SET ver_situacao     = 'PUBLICADA',
               ver_publicada_em = SYS_EXTRACT_UTC(SYSTIMESTAMP),
               usu_id           = p_usu_id
         WHERE ver_id = p_ver_id;
    END publicar;

END PKG_CALCULO;
/
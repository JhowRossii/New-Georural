-- Os indicadores do marco 8: ICV, IRL, ISAP, IDESMAT e IFC.
--
-- O IAE ficou no PKG_CALCULO, onde nasceu junto da maquina de versao,
-- hash, qualidade e publicacao. Estes cinco moram aqui e chamam aquela
-- maquina. A duplicacao de forma entre os seis e deliberada e esta
-- registrada: unificar os sete numa rotina generica e refatoracao para
-- DEPOIS de todos provados, nao antes -- mexer em calculo provado para
-- deixar bonito e como se perde um numero certo.
--
-- Duas regras valem para todos, as duas vindas do IAE:
--   MEDE-SE com o dissolvido e LISTA-SE com as feicoes.
--   O IMOVEL E A UNIAO DAS FEICOES COM O MESMO IDENTIFICADOR.
--
-- A segunda e nova e consequente. O CAR traz o perimetro em mais de um
-- tema -- "Area do Imovel" e "Area Liquida do Imovel" -- e medir feicao
-- a feicao conta o mesmo imovel duas vezes. Agrupar por identificador e
-- unir resolve isso E o caso de um extrato com milhares de imoveis, que
-- dissolver a camada inteira estragaria.

CREATE OR REPLACE PACKAGE PKG_INDICADORES AS

    -- US#22. Vegetacao nativa dentro do imovel, em ha e em %.
    -- p_filtro_tema e a ancora que separa a vegetacao do resto da
    -- cobertura do solo. Fica como argumento, e nao escondido no
    -- codigo, porque e conhecimento da fonte e muda com ela.
    FUNCTION calcular_icv(
        p_exe_imovel     NUMBER,  p_camada_imovel VARCHAR2,
        p_exe_veg        NUMBER,  p_camada_veg    VARCHAR2,
        p_filtro_tema    VARCHAR2,
        p_competencia    VARCHAR2, p_usu_id       NUMBER
    ) RETURN NUMBER;

    -- US#12. Reserva Legal sobre a area do imovel, contra o minimo do
    -- bioma, com deficit ou excedente em hectares.
    FUNCTION calcular_irl(
        p_exe_imovel     NUMBER,  p_camada_imovel VARCHAR2,
        p_exe_rl         NUMBER,  p_camada_rl     VARCHAR2,
        p_competencia    VARCHAR2, p_usu_id       NUMBER
    ) RETURN NUMBER;

    -- US#24. Sobreposicao com areas protegidas, por categoria.
    FUNCTION calcular_isap(
        p_exe_imovel     NUMBER,  p_camada_imovel VARCHAR2,
        p_exe_prot       NUMBER,  p_camada_prot   VARCHAR2,
        p_competencia    VARCHAR2, p_usu_id       NUMBER
    ) RETURN NUMBER;

    -- US#25. Supressao posterior a cada um dos tres marcos.
    FUNCTION calcular_idesmat(
        p_exe_imovel     NUMBER,  p_camada_imovel VARCHAR2,
        p_exe_des        NUMBER,  p_camada_des    VARCHAR2,
        p_competencia    VARCHAR2, p_usu_id       NUMBER
    ) RETURN NUMBER;

    -- US#26. Focos de calor por 1.000 ha de imovel, no periodo.
    FUNCTION calcular_ifc(
        p_exe_imovel     NUMBER,  p_camada_imovel VARCHAR2,
        p_exe_foco       NUMBER,  p_camada_foco   VARCHAR2,
        p_de             DATE,     p_ate          DATE,
        p_competencia    VARCHAR2, p_usu_id       NUMBER
    ) RETURN NUMBER;

    -- US#23. Area de APP COM vegetacao nativa dividida pela APP total do
    -- imovel, e o passivo a recuperar em hectares.
    --
    -- E o unico dos sete que mede uma camada contra OUTRA camada, e nao
    -- contra o imovel: o denominador e a APP, nao a area do imovel. Por
    -- isso rin_area_base_ha guarda a APP -- a regra da casa e que a base
    -- e sempre o denominador do indicador.
    --
    -- Os dois filtros sao argumento porque o vocabulario do SICAR e
    -- aberto: "APP Total" separa o total das parcelas por tipo de curso
    -- d'agua, e sem ele a APP sairia somada varias vezes.
    FUNCTION calcular_iapp(
        p_exe_imovel     NUMBER,  p_camada_imovel VARCHAR2,
        p_exe_app        NUMBER,  p_camada_app    VARCHAR2, p_filtro_app VARCHAR2,
        p_exe_veg        NUMBER,  p_camada_veg    VARCHAR2, p_filtro_veg VARCHAR2,
        p_competencia    VARCHAR2, p_usu_id       NUMBER
    ) RETURN NUMBER;

    -- O ano PRODES vai de 1 de agosto a 31 de julho: o ano N cobre
    -- 01/08/(N-1) a 31/07/N. Devolve o primeiro ano INTEIRAMENTE
    -- posterior ao marco.
    FUNCTION primeiro_ano_depois(p_marco DATE) RETURN NUMBER;

    -- E o ano que o marco corta ao meio, ou NULL quando o marco cai
    -- exatamente na fronteira (e o caso do 31/07).
    FUNCTION ano_atravessado(p_marco DATE) RETURN NUMBER;

END PKG_INDICADORES;
/

CREATE OR REPLACE PACKAGE BODY PKG_INDICADORES AS

    FUNCTION primeiro_ano_depois(p_marco DATE) RETURN NUMBER IS
        v_ano_do_marco NUMBER;
    BEGIN
        v_ano_do_marco := CASE WHEN TO_NUMBER(TO_CHAR(p_marco, 'MM')) >= 8
                               THEN TO_NUMBER(TO_CHAR(p_marco, 'YYYY')) + 1
                               ELSE TO_NUMBER(TO_CHAR(p_marco, 'YYYY')) END;
        RETURN v_ano_do_marco + 1;
    END primeiro_ano_depois;

    FUNCTION ano_atravessado(p_marco DATE) RETURN NUMBER IS
        v_ano NUMBER;
    BEGIN
        -- 31 de julho e o ultimo dia do ano PRODES: nao sobra nada dele
        -- depois do marco, entao nao ha ano cortado.
        IF TO_CHAR(p_marco, 'MMDD') = '0731' THEN
            RETURN NULL;
        END IF;
        v_ano := CASE WHEN TO_NUMBER(TO_CHAR(p_marco, 'MM')) >= 8
                      THEN TO_NUMBER(TO_CHAR(p_marco, 'YYYY')) + 1
                      ELSE TO_NUMBER(TO_CHAR(p_marco, 'YYYY')) END;
        RETURN v_ano;
    END ano_atravessado;

    -- A regra vigente do indicador, ou erro com a frase pronta.
    FUNCTION regra_vigente(p_indicador VARCHAR2) RETURN NUMBER IS
        v_rec NUMBER;
    BEGIN
        SELECT rec_id INTO v_rec FROM REGRA_CALCULO
         WHERE rec_indicador = p_indicador AND rec_situacao = 'VIGENTE';
        RETURN v_rec;
    EXCEPTION WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(-20061,
            'Nao ha regra vigente para o ' || p_indicador ||
            '. Cadastre e promova uma antes de calcular.');
    END regra_vigente;

    FUNCTION parametro(p_rec NUMBER, p_chave VARCHAR2) RETURN VARCHAR2 IS
        v_valor VARCHAR2(400);
    BEGIN
        SELECT par_valor INTO v_valor FROM PARAMETRO_REGRA
         WHERE rec_id = p_rec AND par_chave = p_chave;
        RETURN v_valor;
    EXCEPTION WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(-20062,
            'A regra vigente nao declara o parametro "' || p_chave || '".');
    END parametro;

    -- Abre a versao e registra os dois insumos. Devolve o ver_id.
    FUNCTION abrir_versao(
        p_indicador VARCHAR2, p_rec NUMBER, p_competencia VARCHAR2, p_usu_id NUMBER,
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2, p_imoveis NUMBER,
        p_exe_outra NUMBER, p_camada_outra VARCHAR2, p_papel VARCHAR2, p_feicoes NUMBER
    ) RETURN NUMBER IS
        v_ver NUMBER;
    BEGIN
        INSERT INTO VERSAO_RESULTADO (ver_indicador, rec_id, ver_competencia, usu_id)
        VALUES (p_indicador, p_rec, p_competencia, p_usu_id)
        RETURNING ver_id INTO v_ver;

        INSERT INTO VERSAO_INSUMO (ver_id, exe_id, vin_papel, vin_camada, vin_feicoes)
        VALUES (v_ver, p_exe_imovel, 'IMOVEL', p_camada_imovel, p_imoveis);

        INSERT INTO VERSAO_INSUMO (ver_id, exe_id, vin_papel, vin_camada, vin_feicoes)
        VALUES (v_ver, p_exe_outra, p_papel, p_camada_outra, p_feicoes);

        RETURN v_ver;
    END abrir_versao;

    -- Fecha a versao: grava a contagem e o hash. O hash sai ANTES do
    -- UPDATE -- dentro dele seria ORA-04091, tabela mutante.
    PROCEDURE fechar_versao(p_ver NUMBER, p_registros NUMBER) IS
        v_hash VARCHAR2(64);
    BEGIN
        v_hash := PKG_CALCULO.hash_da_versao(p_ver);
        UPDATE VERSAO_RESULTADO
           SET ver_registros = p_registros, ver_hash = v_hash
         WHERE ver_id = p_ver;
    END fechar_versao;

    FUNCTION conta_imoveis(p_exe NUMBER, p_camada VARCHAR2) RETURN NUMBER IS
        v_n NUMBER;
    BEGIN
        SELECT COUNT(DISTINCT fet_identificador) INTO v_n
          FROM FEICAO_TRATADA
         WHERE exe_id = p_exe AND fet_camada = p_camada AND fet_area_ha > 0;
        IF v_n = 0 THEN
            RAISE_APPLICATION_ERROR(-20063,
                'A execucao ' || p_exe || ' nao tem imovel de area positiva na camada "' ||
                p_camada || '".');
        END IF;
        RETURN v_n;
    END conta_imoveis;

    FUNCTION calcular_icv(
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2,
        p_exe_veg NUMBER, p_camada_veg VARCHAR2,
        p_filtro_tema VARCHAR2,
        p_competencia VARCHAR2, p_usu_id NUMBER
    ) RETURN NUMBER IS
        v_rec      NUMBER;
        v_ver      NUMBER;
        v_rin      NUMBER;
        v_imoveis  NUMBER;
        v_vegs     NUMBER;
        v_area     NUMBER;
        v_pct      NUMBER;
        v_quantos  NUMBER;
        v_uniao    SDO_GEOMETRY;
        v_filtro   VARCHAR2(200) := '%' || UPPER(NVL(p_filtro_tema, 'REMANESCENTE')) || '%';
    BEGIN
        v_rec := regra_vigente('ICV');
        v_imoveis := conta_imoveis(p_exe_imovel, p_camada_imovel);

        SELECT COUNT(*) INTO v_vegs FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_veg AND fet_camada = p_camada_veg
           AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_filtro;

        v_ver := abrir_versao('ICV', v_rec, p_competencia, p_usu_id,
                              p_exe_imovel, p_camada_imovel, v_imoveis,
                              p_exe_veg, p_camada_veg, 'VEGETACAO', v_vegs);

        FOR imovel IN (SELECT fet_identificador AS ident, MIN(fet_id) AS fet_id,
                              SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) AS geom
                         FROM FEICAO_TRATADA
                        WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel
                          AND fet_area_ha > 0
                        GROUP BY fet_identificador) LOOP

            DECLARE
                v_area_imovel NUMBER := ROUND(PKG_GEO.area_ha(imovel.geom), 4);
            BEGIN
                -- A vegetacao do imovel sai da UNIAO das feicoes que o
                -- tocam: dois poligonos de remanescente sobrepostos
                -- contariam duas vezes se fossem somados.
                SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) INTO v_uniao
                  FROM FEICAO_TRATADA
                 WHERE exe_id = p_exe_veg AND fet_camada = p_camada_veg
                   AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_filtro
                   AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE';

                v_area := CASE WHEN v_uniao IS NULL THEN 0
                               ELSE ROUND(PKG_GEO.area_intersecao_ha(v_uniao, imovel.geom), 4) END;
                v_pct  := ROUND(v_area / v_area_imovel * 100, 4);

                INSERT INTO RESULTADO_INDICADOR
                    (ver_id, fet_id, rin_identificador, rin_area_base_ha, rin_valor_ha, rin_valor_pct)
                VALUES
                    (v_ver, imovel.fet_id, imovel.ident, v_area_imovel, v_area, v_pct)
                RETURNING rin_id INTO v_rin;

                v_quantos := 0;
                FOR veg IN (SELECT fet_identificador, fet_geom,
                                   JSON_VALUE(fet_atributos, '$.tema') AS tema
                              FROM FEICAO_TRATADA
                             WHERE exe_id = p_exe_veg AND fet_camada = p_camada_veg
                               AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_filtro
                               AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE'
                             ORDER BY fet_id) LOOP
                    DECLARE
                        v_parte NUMBER;
                    BEGIN
                        v_parte := ROUND(PKG_GEO.area_intersecao_ha(veg.fet_geom, imovel.geom), 4);
                        IF v_parte > 0 THEN
                            INSERT INTO RESULTADO_DETALHE
                                (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                            VALUES
                                (v_rin, 'VEGETACAO', SUBSTR(veg.tema, 1, 254), v_parte,
                                 ROUND(v_parte / v_area_imovel * 100, 4));
                            v_quantos := v_quantos + 1;
                        END IF;
                    END;
                END LOOP;

                UPDATE RESULTADO_INDICADOR SET rin_ocorrencias = v_quantos WHERE rin_id = v_rin;
            END;
        END LOOP;

        fechar_versao(v_ver, v_imoveis);
        RETURN v_ver;
    END calcular_icv;

    FUNCTION calcular_irl(
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2,
        p_exe_rl NUMBER, p_camada_rl VARCHAR2,
        p_competencia VARCHAR2, p_usu_id NUMBER
    ) RETURN NUMBER IS
        v_rec     NUMBER;
        v_ver     NUMBER;
        v_rin     NUMBER;
        v_imoveis NUMBER;
        v_rls     NUMBER;
        v_minimo  NUMBER;
        v_area    NUMBER;
        v_pct     NUMBER;
        v_quantos NUMBER;
        v_uniao   SDO_GEOMETRY;
    BEGIN
        v_rec     := regra_vigente('IRL');
        v_minimo  := TO_NUMBER(parametro(v_rec, 'percentual_minimo_mata_atlantica'));
        v_imoveis := conta_imoveis(p_exe_imovel, p_camada_imovel);

        SELECT COUNT(*) INTO v_rls FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_rl AND fet_camada = p_camada_rl;

        v_ver := abrir_versao('IRL', v_rec, p_competencia, p_usu_id,
                              p_exe_imovel, p_camada_imovel, v_imoveis,
                              p_exe_rl, p_camada_rl, 'RESERVA_LEGAL', v_rls);

        FOR imovel IN (SELECT fet_identificador AS ident, MIN(fet_id) AS fet_id,
                              SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) AS geom
                         FROM FEICAO_TRATADA
                        WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel
                          AND fet_area_ha > 0
                        GROUP BY fet_identificador) LOOP
            DECLARE
                v_area_imovel NUMBER := ROUND(PKG_GEO.area_ha(imovel.geom), 4);
                v_exigido     NUMBER;
                v_saldo       NUMBER;
            BEGIN
                -- A RL do imovel vem da UNIAO: o CAR traz "Area de
                -- Reserva Legal Total" e "Reserva Legal Proposta" como
                -- feicoes separadas, e somar contaria a mesma area duas
                -- vezes onde elas coincidem.
                SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) INTO v_uniao
                  FROM FEICAO_TRATADA
                 WHERE exe_id = p_exe_rl AND fet_camada = p_camada_rl
                   AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE';

                v_area := CASE WHEN v_uniao IS NULL THEN 0
                               ELSE ROUND(PKG_GEO.area_intersecao_ha(v_uniao, imovel.geom), 4) END;
                v_pct  := ROUND(v_area / v_area_imovel * 100, 4);

                v_exigido := ROUND(v_area_imovel * v_minimo / 100, 4);
                v_saldo   := ROUND(v_area - v_exigido, 4);

                INSERT INTO RESULTADO_INDICADOR
                    (ver_id, fet_id, rin_identificador, rin_area_base_ha, rin_valor_ha, rin_valor_pct)
                VALUES
                    (v_ver, imovel.fet_id, imovel.ident, v_area_imovel, v_area, v_pct)
                RETURNING rin_id INTO v_rin;

                -- O saldo vai como detalhe, com o rotulo no identificador
                -- e a area sempre positiva: quem le a tela precisa saber
                -- se e deficit ou excedente, e sinal negativo em coluna de
                -- area e convite a soma errada.
                INSERT INTO RESULTADO_DETALHE
                    (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                VALUES
                    (v_rin, 'SALDO',
                     CASE WHEN v_saldo >= 0 THEN 'EXCEDENTE' ELSE 'DEFICIT' END,
                     ABS(v_saldo), ROUND(ABS(v_saldo) / v_area_imovel * 100, 4));

                v_quantos := 0;
                FOR rl IN (SELECT fet_geom, JSON_VALUE(fet_atributos, '$.tema') AS tema
                             FROM FEICAO_TRATADA
                            WHERE exe_id = p_exe_rl AND fet_camada = p_camada_rl
                              AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE'
                            ORDER BY fet_id) LOOP
                    DECLARE
                        v_parte NUMBER;
                    BEGIN
                        v_parte := ROUND(PKG_GEO.area_intersecao_ha(rl.fet_geom, imovel.geom), 4);
                        IF v_parte > 0 THEN
                            INSERT INTO RESULTADO_DETALHE
                                (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                            VALUES
                                (v_rin, 'RESERVA_LEGAL', SUBSTR(rl.tema, 1, 254), v_parte,
                                 ROUND(v_parte / v_area_imovel * 100, 4));
                            v_quantos := v_quantos + 1;
                        END IF;
                    END;
                END LOOP;

                UPDATE RESULTADO_INDICADOR SET rin_ocorrencias = v_quantos WHERE rin_id = v_rin;
            END;
        END LOOP;

        fechar_versao(v_ver, v_imoveis);
        RETURN v_ver;
    END calcular_irl;

    FUNCTION calcular_isap(
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2,
        p_exe_prot NUMBER, p_camada_prot VARCHAR2,
        p_competencia VARCHAR2, p_usu_id NUMBER
    ) RETURN NUMBER IS
        v_rec     NUMBER;
        v_ver     NUMBER;
        v_rin     NUMBER;
        v_imoveis NUMBER;
        v_prots   NUMBER;
        v_area    NUMBER;
        v_pct     NUMBER;
        v_quantos NUMBER;
        v_uniao   SDO_GEOMETRY;
    BEGIN
        v_rec := regra_vigente('ISAP');
        v_imoveis := conta_imoveis(p_exe_imovel, p_camada_imovel);

        SELECT COUNT(*) INTO v_prots FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_prot AND fet_camada = p_camada_prot;

        v_ver := abrir_versao('ISAP', v_rec, p_competencia, p_usu_id,
                              p_exe_imovel, p_camada_imovel, v_imoveis,
                              p_exe_prot, p_camada_prot, 'AREA_PROTEGIDA', v_prots);

        FOR imovel IN (SELECT fet_identificador AS ident, MIN(fet_id) AS fet_id,
                              SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) AS geom
                         FROM FEICAO_TRATADA
                        WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel
                          AND fet_area_ha > 0
                        GROUP BY fet_identificador) LOOP
            DECLARE
                v_area_imovel NUMBER := ROUND(PKG_GEO.area_ha(imovel.geom), 4);
            BEGIN
                -- O total sai do dissolvido de TODAS as categorias: uma UC
                -- sobreposta a uma terra indigena nao pode somar duas vezes
                -- no total do imovel.
                SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) INTO v_uniao
                  FROM FEICAO_TRATADA
                 WHERE exe_id = p_exe_prot AND fet_camada = p_camada_prot
                   AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE';

                v_area := CASE WHEN v_uniao IS NULL THEN 0
                               ELSE ROUND(PKG_GEO.area_intersecao_ha(v_uniao, imovel.geom), 4) END;
                v_pct  := ROUND(v_area / v_area_imovel * 100, 4);

                INSERT INTO RESULTADO_INDICADOR
                    (ver_id, fet_id, rin_identificador, rin_area_base_ha, rin_valor_ha, rin_valor_pct)
                VALUES
                    (v_ver, imovel.fet_id, imovel.ident, v_area_imovel, v_area, v_pct)
                RETURNING rin_id INTO v_rin;

                -- E por categoria, cada uma dissolvida dentro de si. A soma
                -- das categorias pode passar do total, pelo mesmo motivo
                -- que a lista de embargos do IAE passa.
                v_quantos := 0;
                FOR cat IN (SELECT NVL(JSON_VALUE(fet_atributos, '$.categoria'),
                                       NVL(JSON_VALUE(fet_atributos, '$.grupo'), 'AREA_PROTEGIDA')) AS categoria,
                                   SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) AS geom
                              FROM FEICAO_TRATADA
                             WHERE exe_id = p_exe_prot AND fet_camada = p_camada_prot
                               AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE'
                             GROUP BY NVL(JSON_VALUE(fet_atributos, '$.categoria'),
                                          NVL(JSON_VALUE(fet_atributos, '$.grupo'), 'AREA_PROTEGIDA'))) LOOP
                    DECLARE
                        v_parte NUMBER;
                    BEGIN
                        v_parte := ROUND(PKG_GEO.area_intersecao_ha(cat.geom, imovel.geom), 4);
                        IF v_parte > 0 THEN
                            INSERT INTO RESULTADO_DETALHE
                                (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                            VALUES
                                (v_rin, 'PROTEGIDA', SUBSTR(cat.categoria, 1, 254), v_parte,
                                 ROUND(v_parte / v_area_imovel * 100, 4));
                            v_quantos := v_quantos + 1;
                        END IF;
                    END;
                END LOOP;

                UPDATE RESULTADO_INDICADOR SET rin_ocorrencias = v_quantos WHERE rin_id = v_rin;
            END;
        END LOOP;

        fechar_versao(v_ver, v_imoveis);
        RETURN v_ver;
    END calcular_isap;

    FUNCTION calcular_idesmat(
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2,
        p_exe_des NUMBER, p_camada_des VARCHAR2,
        p_competencia VARCHAR2, p_usu_id NUMBER
    ) RETURN NUMBER IS
        TYPE t_chaves IS TABLE OF VARCHAR2(40);
        v_chaves  t_chaves := t_chaves('marco_codigo_florestal', 'marco_2019', 'marco_2020');
        v_rec     NUMBER;
        v_ver     NUMBER;
        v_rin     NUMBER;
        v_imoveis NUMBER;
        v_dess    NUMBER;
        v_uniao   SDO_GEOMETRY;
        v_valor   NUMBER;
        v_quantos NUMBER;
    BEGIN
        v_rec := regra_vigente('IDESMAT');
        v_imoveis := conta_imoveis(p_exe_imovel, p_camada_imovel);

        SELECT COUNT(*) INTO v_dess FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_des AND fet_camada = p_camada_des;

        v_ver := abrir_versao('IDESMAT', v_rec, p_competencia, p_usu_id,
                              p_exe_imovel, p_camada_imovel, v_imoveis,
                              p_exe_des, p_camada_des, 'DESMATAMENTO', v_dess);

        FOR imovel IN (SELECT fet_identificador AS ident, MIN(fet_id) AS fet_id,
                              SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) AS geom
                         FROM FEICAO_TRATADA
                        WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel
                          AND fet_area_ha > 0
                        GROUP BY fet_identificador) LOOP
            DECLARE
                v_area_imovel NUMBER := ROUND(PKG_GEO.area_ha(imovel.geom), 4);
                v_principal   NUMBER := 0;
            BEGIN
                INSERT INTO RESULTADO_INDICADOR
                    (ver_id, fet_id, rin_identificador, rin_area_base_ha, rin_valor_ha, rin_valor_pct)
                VALUES
                    (v_ver, imovel.fet_id, imovel.ident, v_area_imovel, 0, 0)
                RETURNING rin_id INTO v_rin;

                v_quantos := 0;
                FOR i IN 1 .. v_chaves.COUNT LOOP
                    DECLARE
                        v_marco    DATE := TO_DATE(parametro(v_rec, v_chaves(i)), 'YYYY-MM-DD');
                        v_ano_min  NUMBER;
                        v_ano_meio NUMBER;
                    BEGIN
                        v_ano_min  := primeiro_ano_depois(v_marco);
                        v_ano_meio := ano_atravessado(v_marco);

                        -- Conta so os anos PRODES INTEIRAMENTE posteriores
                        -- ao marco. O ano PRODES vai de 1 de agosto a 31 de
                        -- julho, entao o ano que o marco atravessa nao da
                        -- para dividir com granularidade anual.
                        SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) INTO v_uniao
                          FROM FEICAO_TRATADA
                         WHERE exe_id = p_exe_des AND fet_camada = p_camada_des
                           AND TO_NUMBER(JSON_VALUE(fet_atributos, '$.year')) >= v_ano_min
                           AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE';

                        v_valor := CASE WHEN v_uniao IS NULL THEN 0
                                        ELSE ROUND(PKG_GEO.area_intersecao_ha(v_uniao, imovel.geom), 4) END;

                        INSERT INTO RESULTADO_DETALHE
                            (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                        VALUES
                            (v_rin, 'MARCO', v_chaves(i), v_valor,
                             ROUND(v_valor / v_area_imovel * 100, 4));
                        v_quantos := v_quantos + 1;

                        IF i = 1 THEN
                            v_principal := v_valor;
                        END IF;

                        -- O ano cortado ao meio vai separado, rotulado como
                        -- parcial. Soma-lo inflaria; omiti-lo sem dizer
                        -- esconderia. Fica visivel e fora da conta.
                        IF v_ano_meio IS NOT NULL THEN
                            SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) INTO v_uniao
                              FROM FEICAO_TRATADA
                             WHERE exe_id = p_exe_des AND fet_camada = p_camada_des
                               AND TO_NUMBER(JSON_VALUE(fet_atributos, '$.year')) = v_ano_meio
                               AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE';

                            v_valor := CASE WHEN v_uniao IS NULL THEN 0
                                            ELSE ROUND(PKG_GEO.area_intersecao_ha(v_uniao, imovel.geom), 4) END;

                            IF v_valor > 0 THEN
                                INSERT INTO RESULTADO_DETALHE
                                    (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                                VALUES
                                    (v_rin, 'MARCO_PARCIAL',
                                     v_chaves(i) || ' / ano PRODES ' || v_ano_meio, v_valor,
                                     ROUND(v_valor / v_area_imovel * 100, 4));
                                v_quantos := v_quantos + 1;
                            END IF;
                        END IF;
                    END;
                END LOOP;

                UPDATE RESULTADO_INDICADOR
                   SET rin_valor_ha    = v_principal,
                       rin_valor_pct   = ROUND(v_principal / v_area_imovel * 100, 4),
                       rin_ocorrencias = v_quantos
                 WHERE rin_id = v_rin;
            END;
        END LOOP;

        fechar_versao(v_ver, v_imoveis);
        RETURN v_ver;
    END calcular_idesmat;

    FUNCTION calcular_ifc(
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2,
        p_exe_foco NUMBER, p_camada_foco VARCHAR2,
        p_de DATE, p_ate DATE,
        p_competencia VARCHAR2, p_usu_id NUMBER
    ) RETURN NUMBER IS
        v_rec     NUMBER;
        v_ver     NUMBER;
        v_rin     NUMBER;
        v_imoveis NUMBER;
        v_focos   NUMBER;
    BEGIN
        v_rec := regra_vigente('IFC');
        v_imoveis := conta_imoveis(p_exe_imovel, p_camada_imovel);

        SELECT COUNT(*) INTO v_focos FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_foco AND fet_camada = p_camada_foco;

        v_ver := abrir_versao('IFC', v_rec, p_competencia, p_usu_id,
                              p_exe_imovel, p_camada_imovel, v_imoveis,
                              p_exe_foco, p_camada_foco, 'FOCO_CALOR', v_focos);

        FOR imovel IN (SELECT fet_identificador AS ident, MIN(fet_id) AS fet_id,
                              SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) AS geom
                         FROM FEICAO_TRATADA
                        WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel
                          AND fet_area_ha > 0
                        GROUP BY fet_identificador) LOOP
            DECLARE
                v_area_imovel NUMBER := ROUND(PKG_GEO.area_ha(imovel.geom), 4);
                v_conta       NUMBER;
                v_densidade   NUMBER;
            BEGIN
                -- Foco e PONTO: nao tem area, entao a conta e contagem e
                -- nao sobreposicao. O periodo filtra pelo data_pas, cujo
                -- fuso a fonte nao declara -- por isso compara so a data.
                SELECT COUNT(*) INTO v_conta
                  FROM FEICAO_TRATADA
                 WHERE exe_id = p_exe_foco AND fet_camada = p_camada_foco
                   AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE'
                   AND (p_de IS NULL OR
                        TO_DATE(SUBSTR(JSON_VALUE(fet_atributos, '$.data_pas'), 1, 10), 'YYYY-MM-DD') >= p_de)
                   AND (p_ate IS NULL OR
                        TO_DATE(SUBSTR(JSON_VALUE(fet_atributos, '$.data_pas'), 1, 10), 'YYYY-MM-DD') <= p_ate);

                -- Focos por 1.000 ha. NAO e percentual: passa de 100 sem
                -- problema nenhum, e e por isso que a conferencia de
                -- qualidade precisa saber de qual indicador esta falando.
                v_densidade := ROUND(v_conta / v_area_imovel * 1000, 4);

                INSERT INTO RESULTADO_INDICADOR
                    (ver_id, fet_id, rin_identificador, rin_area_base_ha,
                     rin_valor_ha, rin_valor_pct, rin_ocorrencias)
                VALUES
                    (v_ver, imovel.fet_id, imovel.ident, v_area_imovel,
                     0, v_densidade, v_conta)
                RETURNING rin_id INTO v_rin;

                FOR foco IN (SELECT fet_identificador AS ident,
                                    JSON_VALUE(fet_atributos, '$.data_pas') AS quando
                               FROM FEICAO_TRATADA
                              WHERE exe_id = p_exe_foco AND fet_camada = p_camada_foco
                                AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE'
                                AND (p_de IS NULL OR
                                     TO_DATE(SUBSTR(JSON_VALUE(fet_atributos, '$.data_pas'), 1, 10), 'YYYY-MM-DD') >= p_de)
                                AND (p_ate IS NULL OR
                                     TO_DATE(SUBSTR(JSON_VALUE(fet_atributos, '$.data_pas'), 1, 10), 'YYYY-MM-DD') <= p_ate)
                              ORDER BY fet_id) LOOP
                    INSERT INTO RESULTADO_DETALHE
                        (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                    VALUES
                        (v_rin, 'FOCO',
                         SUBSTR(NVL(foco.ident, '-') || ' ' || NVL(foco.quando, ''), 1, 254),
                         0, 0);
                END LOOP;
            END;
        END LOOP;

        fechar_versao(v_ver, v_imoveis);
        RETURN v_ver;
    END calcular_ifc;

    FUNCTION calcular_iapp(
        p_exe_imovel NUMBER, p_camada_imovel VARCHAR2,
        p_exe_app NUMBER, p_camada_app VARCHAR2, p_filtro_app VARCHAR2,
        p_exe_veg NUMBER, p_camada_veg VARCHAR2, p_filtro_veg VARCHAR2,
        p_competencia VARCHAR2, p_usu_id NUMBER
    ) RETURN NUMBER IS
        v_rec     NUMBER;
        v_ver     NUMBER;
        v_rin     NUMBER;
        v_imoveis NUMBER;
        v_apps    NUMBER;
        v_vegs    NUMBER;
        v_quantos NUMBER;
        v_app     SDO_GEOMETRY;
        v_veg     SDO_GEOMETRY;
        v_fapp    VARCHAR2(200) := '%' || UPPER(NVL(p_filtro_app, 'APP TOTAL')) || '%';
        v_fveg    VARCHAR2(200) := '%' || UPPER(NVL(p_filtro_veg, 'REMANESCENTE')) || '%';
    BEGIN
        v_rec := regra_vigente('IAPP');
        v_imoveis := conta_imoveis(p_exe_imovel, p_camada_imovel);

        SELECT COUNT(*) INTO v_apps FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_app AND fet_camada = p_camada_app
           AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_fapp;

        SELECT COUNT(*) INTO v_vegs FROM FEICAO_TRATADA
         WHERE exe_id = p_exe_veg AND fet_camada = p_camada_veg
           AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_fveg;

        v_ver := abrir_versao('IAPP', v_rec, p_competencia, p_usu_id,
                              p_exe_imovel, p_camada_imovel, v_imoveis,
                              p_exe_app, p_camada_app, 'APP', v_apps);

        -- O terceiro insumo: o IAPP e o unico que cruza tres camadas, e
        -- a rastreabilidade exige que a vegetacao usada fique gravada.
        INSERT INTO VERSAO_INSUMO (ver_id, exe_id, vin_papel, vin_camada, vin_feicoes)
        VALUES (v_ver, p_exe_veg, 'VEGETACAO', p_camada_veg, v_vegs);

        FOR imovel IN (SELECT fet_identificador AS ident, MIN(fet_id) AS fet_id,
                              SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) AS geom
                         FROM FEICAO_TRATADA
                        WHERE exe_id = p_exe_imovel AND fet_camada = p_camada_imovel
                          AND fet_area_ha > 0
                        GROUP BY fet_identificador) LOOP
            DECLARE
                v_app_no_imovel SDO_GEOMETRY;
                v_area_app      NUMBER;
                v_conservada    NUMBER;
                v_pct           NUMBER;
                v_passivo       NUMBER;
            BEGIN
                SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) INTO v_app
                  FROM FEICAO_TRATADA
                 WHERE exe_id = p_exe_app AND fet_camada = p_camada_app
                   AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_fapp
                   AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE';

                SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, 0.05)) INTO v_veg
                  FROM FEICAO_TRATADA
                 WHERE exe_id = p_exe_veg AND fet_camada = p_camada_veg
                   AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_fveg
                   AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE';

                v_app_no_imovel := CASE WHEN v_app IS NULL THEN NULL
                                        ELSE PKG_GEO.recortada(v_app, imovel.geom) END;
                v_area_app := CASE WHEN v_app_no_imovel IS NULL THEN 0
                                   ELSE ROUND(PKG_GEO.area_ha(v_app_no_imovel), 4) END;

                v_conservada := CASE WHEN v_app_no_imovel IS NULL OR v_veg IS NULL THEN 0
                                     ELSE ROUND(PKG_GEO.area_intersecao_ha(v_app_no_imovel, v_veg), 4) END;

                -- Imovel sem APP nao e imovel com APP degradada. Dividir
                -- por zero aqui seria inventar um 0% que mente.
                v_pct     := CASE WHEN v_area_app > 0
                                  THEN ROUND(v_conservada / v_area_app * 100, 4) ELSE 0 END;
                v_passivo := ROUND(v_area_app - v_conservada, 4);

                INSERT INTO RESULTADO_INDICADOR
                    (ver_id, fet_id, rin_identificador, rin_area_base_ha, rin_valor_ha, rin_valor_pct)
                VALUES
                    (v_ver, imovel.fet_id, imovel.ident, v_area_app, v_conservada, v_pct)
                RETURNING rin_id INTO v_rin;

                IF v_area_app = 0 THEN
                    INSERT INTO RESULTADO_DETALHE
                        (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                    VALUES (v_rin, 'APP', 'SEM_APP_NO_IMOVEL', 0, 0);
                END IF;

                IF v_area_app > 0 THEN
                    INSERT INTO RESULTADO_DETALHE
                        (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                    VALUES (v_rin, 'PASSIVO', 'A_RECUPERAR', v_passivo,
                            ROUND(v_passivo / v_area_app * 100, 4));
                END IF;

                v_quantos := 0;
                FOR app IN (SELECT fet_geom, JSON_VALUE(fet_atributos, '$.tema') AS tema
                              FROM FEICAO_TRATADA
                             WHERE exe_id = p_exe_app AND fet_camada = p_camada_app
                               AND UPPER(JSON_VALUE(fet_atributos, '$.tema')) LIKE v_fapp
                               AND SDO_ANYINTERACT(fet_geom, imovel.geom) = 'TRUE'
                             ORDER BY fet_id) LOOP
                    DECLARE
                        v_parte NUMBER;
                    BEGIN
                        v_parte := ROUND(PKG_GEO.area_intersecao_ha(app.fet_geom, imovel.geom), 4);
                        IF v_parte > 0 THEN
                            INSERT INTO RESULTADO_DETALHE
                                (rin_id, rde_categoria, rde_identificador, rde_area_ha, rde_pct)
                            VALUES (v_rin, 'APP', SUBSTR(app.tema, 1, 254), v_parte,
                                    ROUND(v_parte / v_area_app * 100, 4));
                            v_quantos := v_quantos + 1;
                        END IF;
                    END;
                END LOOP;

                UPDATE RESULTADO_INDICADOR SET rin_ocorrencias = v_quantos WHERE rin_id = v_rin;
            END;
        END LOOP;

        fechar_versao(v_ver, v_imoveis);
        RETURN v_ver;
    END calcular_iapp;
END PKG_INDICADORES;
/
-- US#21: carga da malha municipal e atribuicao imovel -> municipio.
--
-- As duas sao IDEMPOTENTES de proposito: a carga e um MERGE pelo codigo
-- do IBGE, e a atribuicao apaga a anterior daquela execucao antes de
-- refazer. Rodar duas vezes nao duplica nem deixa orfao.

CREATE OR REPLACE PACKAGE PKG_MUNICIPIO AS

    FUNCTION carregar_malha(p_exe_id NUMBER, p_camada VARCHAR2) RETURN NUMBER;
    FUNCTION atribuir(p_exe_id NUMBER, p_camada VARCHAR2) RETURN NUMBER;

END PKG_MUNICIPIO;
/

CREATE OR REPLACE PACKAGE BODY PKG_MUNICIPIO AS

    -- As chaves do JSON estao em MINUSCULAS. O DBF do IBGE traz CD_MUN e
    -- NM_MUN, mas o leitor normaliza antes de gravar no fet_atributos --
    -- ler pelo nome do DBF traria 399 linhas de nulo sem reclamar.
    FUNCTION carregar_malha(p_exe_id NUMBER, p_camada VARCHAR2) RETURN NUMBER IS
        v_quantos NUMBER;
    BEGIN
        MERGE INTO MUNICIPIO d
        USING (SELECT JSON_VALUE(fet_atributos, '$.cd_mun')  AS codigo,
                      JSON_VALUE(fet_atributos, '$.nm_mun')  AS nome,
                      NVL(JSON_VALUE(fet_atributos, '$.sigla_uf'), 'PR') AS uf,
                      fet_geom     AS geom,
                      fet_area_ha  AS area_ha
                 FROM FEICAO_TRATADA
                WHERE exe_id = p_exe_id
                  AND fet_camada = p_camada
                  AND JSON_VALUE(fet_atributos, '$.cd_mun') IS NOT NULL
                  AND JSON_VALUE(fet_atributos, '$.nm_mun') IS NOT NULL) s
           ON (d.mun_codigo_ibge = s.codigo)
         WHEN MATCHED THEN
            UPDATE SET d.mun_nome = s.nome, d.mun_uf = s.uf, d.mun_geom = s.geom,
                       d.mun_area_ha = s.area_ha, d.exe_id = p_exe_id
         WHEN NOT MATCHED THEN
            INSERT (mun_codigo_ibge, mun_nome, mun_uf, mun_geom, mun_area_ha, exe_id)
            VALUES (s.codigo, s.nome, s.uf, s.geom, s.area_ha, p_exe_id);

        v_quantos := SQL%ROWCOUNT;

        IF v_quantos = 0 THEN
            RAISE_APPLICATION_ERROR(-20061,
                'A execucao ' || p_exe_id || ' nao tem nenhuma feicao com cd_mun e nm_mun na camada "'
                || p_camada || '". A malha municipal do IBGE e a fonte desta carga.');
        END IF;

        RETURN v_quantos;
    END carregar_malha;

    -- Um imovel pode atravessar divisa. Grava TODAS as intersecoes com
    -- area positiva e marca a maior como principal; o consolidado conta
    -- o imovel uma vez so, no principal.
    FUNCTION atribuir(p_exe_id NUMBER, p_camada VARCHAR2) RETURN NUMBER IS
        v_municipios NUMBER;
        v_quantos    NUMBER := 0;
        v_area       NUMBER;
    BEGIN
        SELECT COUNT(*) INTO v_municipios FROM MUNICIPIO;
        IF v_municipios = 0 THEN
            RAISE_APPLICATION_ERROR(-20062,
                'Nao ha municipio carregado. Carregue a malha do IBGE antes de atribuir.');
        END IF;

        DELETE FROM FEICAO_MUNICIPIO
         WHERE fet_id IN (SELECT fet_id FROM FEICAO_TRATADA
                           WHERE exe_id = p_exe_id AND fet_camada = p_camada);

        FOR f IN (SELECT fet_id, fet_geom FROM FEICAO_TRATADA
                   WHERE exe_id = p_exe_id AND fet_camada = p_camada
                     AND fet_area_ha > 0
                   ORDER BY fet_id) LOOP

            -- O ANYINTERACT usa o indice espacial da MUNICIPIO e corta de
            -- 399 para dois ou tres candidatos antes de medir area.
            FOR m IN (SELECT mun_id, mun_geom FROM MUNICIPIO
                       WHERE SDO_ANYINTERACT(mun_geom, f.fet_geom) = 'TRUE') LOOP

                v_area := ROUND(PKG_GEO.area_intersecao_ha(f.fet_geom, m.mun_geom), 4);
                IF v_area > 0 THEN
                    INSERT INTO FEICAO_MUNICIPIO (fet_id, mun_id, fmu_area_ha)
                    VALUES (f.fet_id, m.mun_id, v_area);
                    v_quantos := v_quantos + 1;
                END IF;
            END LOOP;
        END LOOP;

        -- Desempate pelo mun_id, para o resultado ser deterministico:
        -- duas intersecoes de area identica nao podem virar dois
        -- principais -- o indice unico recusaria, e com razao.
        UPDATE FEICAO_MUNICIPIO x
           SET x.fmu_principal = 'S'
         WHERE x.ROWID IN (
             SELECT rid FROM (
                 SELECT y.ROWID AS rid,
                        ROW_NUMBER() OVER (PARTITION BY y.fet_id
                                           ORDER BY y.fmu_area_ha DESC, y.mun_id) AS ordem
                   FROM FEICAO_MUNICIPIO y
                  WHERE y.fet_id IN (SELECT fet_id FROM FEICAO_TRATADA
                                      WHERE exe_id = p_exe_id AND fet_camada = p_camada))
              WHERE ordem = 1);

        RETURN v_quantos;
    END atribuir;

END PKG_MUNICIPIO;
/
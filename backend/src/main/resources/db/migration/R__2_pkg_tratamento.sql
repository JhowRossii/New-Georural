-- US#32 (dissolver, padronizar, medir) e US#09 (recortar pelo Parana,
-- guardar na zona tratada, registrar cada transformacao).
--
-- O que este pacote NAO faz, de proposito: dissolver por cima das
-- feicoes. A FEICAO_TRATADA guarda uma linha por feicao e o dissolve vai
-- para CAMADA_DISSOLVIDA, separado. No projeto anterior o dissolve era
-- feito antes de medir e apagava qual embargo era qual -- a identidade
-- so foi recuperada depois, a mao.

CREATE OR REPLACE PACKAGE PKG_TRATAMENTO AS

    FUNCTION gravar_feicao(
        p_exe_id        NUMBER,
        p_arq_id        NUMBER,
        p_con_id        NUMBER,
        p_camada        VARCHAR2,
        p_identificador VARCHAR2,
        p_wkt           CLOB,
        p_atributos     CLOB,
        p_area_declarada NUMBER,
        p_limite_codigo VARCHAR2
    ) RETURN VARCHAR2;

    PROCEDURE registrar(
        p_exe_id  NUMBER,
        p_tipo    VARCHAR2,
        p_camada  VARCHAR2,
        p_entrou  NUMBER,
        p_saiu    NUMBER,
        p_detalhe VARCHAR2
    );

    PROCEDURE dissolver(p_exe_id NUMBER, p_camada VARCHAR2);

    PROCEDURE construir_limite(
        p_codigo  VARCHAR2,
        p_nome    VARCHAR2,
        p_exe_id  NUMBER,
        p_arq_id  NUMBER,
        p_usu_id  NUMBER
    );

END PKG_TRATAMENTO;
/

CREATE OR REPLACE PACKAGE BODY PKG_TRATAMENTO AS

    PROCEDURE registrar(p_exe_id NUMBER, p_tipo VARCHAR2, p_camada VARCHAR2,
                        p_entrou NUMBER, p_saiu NUMBER, p_detalhe VARCHAR2) IS
        v_ordem NUMBER;
    BEGIN
        SELECT NVL(MAX(tra_ordem), 0) + 1 INTO v_ordem
          FROM TRANSFORMACAO_APLICADA WHERE exe_id = p_exe_id;

        INSERT INTO TRANSFORMACAO_APLICADA
            (exe_id, tra_ordem, tra_tipo, tra_camada, tra_entrou, tra_saiu, tra_detalhe)
        VALUES (p_exe_id, v_ordem, p_tipo, p_camada, p_entrou, p_saiu, SUBSTR(p_detalhe, 1, 600));
    END registrar;

    -- Devolve o que aconteceu com a feicao, em uma palavra. Quem chama
    -- conta as palavras e e assim que a etapa monta o resumo.
    FUNCTION gravar_feicao(
        p_exe_id NUMBER, p_arq_id NUMBER, p_con_id NUMBER,
        p_camada VARCHAR2, p_identificador VARCHAR2,
        p_wkt CLOB, p_atributos CLOB, p_area_declarada NUMBER,
        p_limite_codigo VARCHAR2
    ) RETURN VARCHAR2 IS
        v_geom     SDO_GEOMETRY;
        v_boa      SDO_GEOMETRY;
        v_limite   SDO_GEOMETRY;
        v_cortada  SDO_GEOMETRY;
        v_antes    NUMBER;
        v_depois   NUMBER;
        v_tipo     NUMBER;
        v_recortou CHAR(1) := 'N';
    BEGIN
        v_geom := PKG_GEO.de_wkt(p_wkt);
        IF v_geom IS NULL THEN
            RETURN 'SEM_GEOMETRIA';
        END IF;

        v_boa := PKG_GEO.corrigida(v_geom);
        IF v_boa IS NULL THEN
            RETURN 'GEOMETRIA_INVALIDA';
        END IF;

        -- O segundo par de digitos do SDO_GTYPE diz o que a geometria e:
        -- 01 ponto, 02 linha, 03 poligono, 05 multiponto, 06 multilinha,
        -- 07 multipoligono. Isto decide COMO perguntar se ela esta
        -- dentro do limite, e nao e detalhe: a area de um ponto e zero,
        -- entao o teste por area reprovaria TODO foco de calor do INPE.
        v_tipo  := MOD(v_boa.SDO_GTYPE, 100);
        v_antes := NVL(PKG_GEO.area_ha(v_boa), 0);

        IF p_limite_codigo IS NOT NULL THEN
            BEGIN
                SELECT lim_geom INTO v_limite
                  FROM LIMITE_RECORTE WHERE lim_codigo = p_limite_codigo;
            EXCEPTION
                WHEN NO_DATA_FOUND THEN
                    v_limite := NULL;
            END;
        END IF;

        IF v_limite IS NOT NULL THEN
            IF v_tipo IN (3, 7) THEN
                -- poligono: recorta e compara area
                v_cortada := PKG_GEO.recortada(v_boa, v_limite);
                v_depois  := NVL(PKG_GEO.area_ha(v_cortada), 0);
                IF v_cortada IS NULL OR v_depois <= 0 THEN
                    RETURN 'FORA_DO_LIMITE';
                END IF;
                -- so marca recorte quando de fato tirou area
                IF v_antes - v_depois > 0.0001 THEN
                    v_recortou := 'S';
                    v_boa := v_cortada;
                END IF;
            ELSE
                -- ponto e linha nao tem area: a pergunta e se ha
                -- interacao com o limite, e a geometria nao muda.
                IF SDO_GEOM.RELATE(v_boa, 'ANYINTERACT', v_limite,
                                   PKG_GEO.TOLERANCIA) <> 'TRUE' THEN
                    RETURN 'FORA_DO_LIMITE';
                END IF;
            END IF;
        END IF;

        INSERT INTO FEICAO_TRATADA
            (exe_id, arq_id, con_id, fet_camada, fet_identificador, fet_geom,
             fet_area_declarada_ha, fet_area_antes_ha, fet_recortada, fet_atributos)
        VALUES
            (p_exe_id, p_arq_id, p_con_id, p_camada, SUBSTR(p_identificador, 1, 254), v_boa,
             p_area_declarada, CASE WHEN v_recortou = 'S' THEN v_antes END,
             v_recortou, p_atributos);

        RETURN CASE WHEN v_recortou = 'S' THEN 'RECORTADA' ELSE 'GRAVADA' END;
    END gravar_feicao;

    -- Uniao em dois estagios. SDO_AGGR_UNION sobre 399 municipios de uma
    -- vez e sequencial e custa caro; agrupar em 20 lotes e unir os 20
    -- resultados faz o mesmo trabalho em uma fracao do tempo.
    PROCEDURE dissolver(p_exe_id NUMBER, p_camada VARCHAR2) IS
        v_geom   SDO_GEOMETRY;
        v_quant  NUMBER;
        v_soma   NUMBER;
        v_tipo   NUMBER;
    BEGIN
        SELECT COUNT(*), NVL(SUM(f.fet_area_ha), 0), MAX(MOD(f.fet_geom.SDO_GTYPE, 100))
          INTO v_quant, v_soma, v_tipo
          FROM FEICAO_TRATADA f WHERE f.exe_id = p_exe_id AND f.fet_camada = p_camada;

        IF v_quant = 0 THEN
            RETURN;
        END IF;

        -- Unir pontos devolve um multiponto de area zero: trabalho caro
        -- e resultado sem uso. O dissolve existe para somar area sem
        -- contar sobreposicao duas vezes, e ponto nao tem nem uma nem
        -- outra.
        IF v_tipo NOT IN (3, 7) THEN
            registrar(p_exe_id, 'DISSOLVE', p_camada, v_quant, v_quant,
                'Camada de ponto ou linha: dissolve nao se aplica, nao ha area para unir.');
            RETURN;
        END IF;

        SELECT SDO_AGGR_UNION(SDOAGGRTYPE(g, PKG_GEO.TOLERANCIA)) INTO v_geom FROM (
            SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, PKG_GEO.TOLERANCIA)) AS g
              FROM (SELECT fet_geom, NTILE(20) OVER (ORDER BY fet_id) AS lote
                      FROM FEICAO_TRATADA
                     WHERE exe_id = p_exe_id AND fet_camada = p_camada)
             GROUP BY lote);

        DELETE FROM CAMADA_DISSOLVIDA WHERE exe_id = p_exe_id AND cdi_camada = p_camada;

        INSERT INTO CAMADA_DISSOLVIDA (exe_id, cdi_camada, cdi_geom, cdi_feicoes, cdi_soma_partes_ha)
        VALUES (p_exe_id, p_camada, v_geom, v_quant, v_soma);

        registrar(p_exe_id, 'DISSOLVE', p_camada, v_quant, 1,
            'Soma das partes ' || ROUND(v_soma, 4) || ' ha. A diferenca para a area dissolvida e a sobreposicao.');
    END dissolver;

    -- O limite do Parana nasce daqui: dissolver os municipios do IBGE
    -- que acabaram de entrar na zona tratada.
    PROCEDURE construir_limite(p_codigo VARCHAR2, p_nome VARCHAR2,
                               p_exe_id NUMBER, p_arq_id NUMBER, p_usu_id NUMBER) IS
        v_geom  SDO_GEOMETRY;
        v_quant NUMBER;
    BEGIN
        SELECT COUNT(*) INTO v_quant FROM FEICAO_TRATADA WHERE exe_id = p_exe_id;
        IF v_quant = 0 THEN
            RAISE_APPLICATION_ERROR(-20031,
                'A rodada nao tem feicao tratada nenhuma, entao nao ha o que dissolver em limite.');
        END IF;

        SELECT SDO_AGGR_UNION(SDOAGGRTYPE(g, PKG_GEO.TOLERANCIA)) INTO v_geom FROM (
            SELECT SDO_AGGR_UNION(SDOAGGRTYPE(fet_geom, PKG_GEO.TOLERANCIA)) AS g
              FROM (SELECT fet_geom, NTILE(20) OVER (ORDER BY fet_id) AS lote
                      FROM FEICAO_TRATADA WHERE exe_id = p_exe_id)
             GROUP BY lote);

        DELETE FROM LIMITE_RECORTE WHERE lim_codigo = p_codigo;

        INSERT INTO LIMITE_RECORTE (lim_codigo, lim_nome, lim_geom, lim_feicoes, arq_id, usu_id)
        VALUES (p_codigo, p_nome, v_geom, v_quant, p_arq_id, p_usu_id);

        registrar(p_exe_id, 'DISSOLVE', NULL, v_quant, 1,
            'Limite ' || p_codigo || ' construido dissolvendo ' || v_quant || ' feicoes.');
    END construir_limite;

END PKG_TRATAMENTO;
/
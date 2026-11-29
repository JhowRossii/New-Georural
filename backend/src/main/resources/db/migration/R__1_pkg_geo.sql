-- US#01: a funcao unica de medida.
--
-- No projeto anterior PKG_GEO.area_equivalente_ha existia e tinha ZERO
-- chamadores, e a logica de area acabou espalhada. Aqui a funcao nao
-- depende de ninguem lembrar de chama-la: o gatilho do R__3 preenche
-- fet_area_ha com ela em todo INSERT e todo UPDATE de geometria. Nao ha
-- caminho para gravar area que nao passe por aqui.
--
-- Medida no elipsoide, em 4674. Nao se projeta para medir: provado
-- neste banco que o elipsoide bate com a formula exata em 1 parte em 8
-- milhoes, e que a policonica 5880 infla 0,21%.

CREATE OR REPLACE PACKAGE PKG_GEO AS

    TOLERANCIA  CONSTANT NUMBER := 0.05;   -- metros, dado geodesico
    SRID        CONSTANT NUMBER := 4674;   -- SIRGAS 2000

    FUNCTION area_ha(p_geom SDO_GEOMETRY) RETURN NUMBER;
    FUNCTION perimetro_m(p_geom SDO_GEOMETRY) RETURN NUMBER;
    FUNCTION de_wkt(p_wkt CLOB) RETURN SDO_GEOMETRY;
    FUNCTION diagnostico(p_geom SDO_GEOMETRY) RETURN VARCHAR2;
    FUNCTION corrigida(p_geom SDO_GEOMETRY) RETURN SDO_GEOMETRY;
    FUNCTION recortada(p_geom SDO_GEOMETRY, p_limite SDO_GEOMETRY) RETURN SDO_GEOMETRY;
    FUNCTION area_intersecao_ha(p_a SDO_GEOMETRY, p_b SDO_GEOMETRY) RETURN NUMBER;

END PKG_GEO;
/

CREATE OR REPLACE PACKAGE BODY PKG_GEO AS

    FUNCTION area_ha(p_geom SDO_GEOMETRY) RETURN NUMBER IS
    BEGIN
        IF p_geom IS NULL THEN
            RETURN NULL;
        END IF;
        RETURN SDO_GEOM.SDO_AREA(p_geom, TOLERANCIA, 'unit=HECTARE');
    END area_ha;

    FUNCTION perimetro_m(p_geom SDO_GEOMETRY) RETURN NUMBER IS
    BEGIN
        IF p_geom IS NULL THEN
            RETURN NULL;
        END IF;
        RETURN SDO_GEOM.SDO_LENGTH(p_geom, TOLERANCIA, 'unit=METER');
    END perimetro_m;

    -- FROM_WKTGEOMETRY devolve a geometria SEM SRID. Sem o SRID, o
    -- Oracle mede em grau quadrado e a area sai sem sentido.
    FUNCTION de_wkt(p_wkt CLOB) RETURN SDO_GEOMETRY IS
        v SDO_GEOMETRY;
    BEGIN
        IF p_wkt IS NULL OR DBMS_LOB.GETLENGTH(p_wkt) = 0 THEN
            RETURN NULL;
        END IF;
        v := SDO_UTIL.FROM_WKTGEOMETRY(p_wkt);
        v.SDO_SRID := SRID;
        RETURN v;
    END de_wkt;

    FUNCTION diagnostico(p_geom SDO_GEOMETRY) RETURN VARCHAR2 IS
    BEGIN
        IF p_geom IS NULL THEN
            RETURN 'GEOMETRIA NULA';
        END IF;
        RETURN SDO_GEOM.VALIDATE_GEOMETRY_WITH_CONTEXT(p_geom, TOLERANCIA);
    END diagnostico;

    -- RECTIFY_GEOMETRY conserta anel invertido, vertice repetido e
    -- auto-interseccao simples. Quando nao consegue devolve NULL, e
    -- quem chama trata isso como descarte -- nunca como "passou".
    FUNCTION corrigida(p_geom SDO_GEOMETRY) RETURN SDO_GEOMETRY IS
    BEGIN
        IF p_geom IS NULL THEN
            RETURN NULL;
        END IF;
        IF diagnostico(p_geom) = 'TRUE' THEN
            RETURN p_geom;
        END IF;
        RETURN SDO_UTIL.RECTIFY_GEOMETRY(p_geom, TOLERANCIA);
    EXCEPTION
        WHEN OTHERS THEN
            RETURN NULL;
    END corrigida;

    FUNCTION recortada(p_geom SDO_GEOMETRY, p_limite SDO_GEOMETRY) RETURN SDO_GEOMETRY IS
    BEGIN
        IF p_geom IS NULL OR p_limite IS NULL THEN
            RETURN p_geom;
        END IF;
        RETURN SDO_GEOM.SDO_INTERSECTION(p_geom, p_limite, TOLERANCIA);
    END recortada;

    FUNCTION area_intersecao_ha(p_a SDO_GEOMETRY, p_b SDO_GEOMETRY) RETURN NUMBER IS
        v SDO_GEOMETRY;
    BEGIN
        v := recortada(p_a, p_b);
        RETURN NVL(area_ha(v), 0);
    END area_intersecao_ha;

END PKG_GEO;
/
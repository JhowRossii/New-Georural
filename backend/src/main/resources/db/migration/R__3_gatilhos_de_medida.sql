-- O que garante que a US#01 nao se repita como no projeto anterior.
--
-- La a funcao de medida existia e ninguem chamava. Aqui a aplicacao NAO
-- consegue gravar area: o que ela mandar nessas colunas e sobrescrito.
-- Uma medida, um lugar, sem depender de disciplina de quem escreve o
-- INSERT -- e vale para JPA, para SQL na mao e para o Airflow amanha.

CREATE OR REPLACE TRIGGER trg_feicao_medida
BEFORE INSERT OR UPDATE OF fet_geom ON FEICAO_TRATADA
FOR EACH ROW
BEGIN
    :NEW.fet_area_ha     := PKG_GEO.area_ha(:NEW.fet_geom);
    :NEW.fet_perimetro_m := PKG_GEO.perimetro_m(:NEW.fet_geom);
END;
/

CREATE OR REPLACE TRIGGER trg_dissolvida_medida
BEFORE INSERT OR UPDATE OF cdi_geom ON CAMADA_DISSOLVIDA
FOR EACH ROW
BEGIN
    :NEW.cdi_area_ha := PKG_GEO.area_ha(:NEW.cdi_geom);
END;
/

CREATE OR REPLACE TRIGGER trg_limite_medida
BEFORE INSERT OR UPDATE OF lim_geom ON LIMITE_RECORTE
FOR EACH ROW
BEGIN
    :NEW.lim_area_ha := PKG_GEO.area_ha(:NEW.lim_geom);
END;
/
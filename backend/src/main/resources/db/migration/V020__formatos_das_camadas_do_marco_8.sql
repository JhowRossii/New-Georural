-- Os formatos aceitos das tres camadas do marco 8.
--
-- A tabela da apresentacao da Visiona lista os formatos de ORIGEM de
-- cada fonte -- o que o orgao publica -- e nao uma restricao do que o
-- sistema pode ler. O catalogo e quem diz o que entra, e GeoJSON e
-- legivel para qualquer camada vetorial: o mesmo LeitorGeometriaGeoJson
-- que ja atende o embargo.
--
-- O FOCO_CALOR fica em CSV e SHP, sem GeoJSON, porque e assim que o
-- INPE publica e porque o esquema dele foi escrito para o CSV: tem
-- separador e camposDeCoordenada. Mudar isso seria mexer no que ja
-- funciona para encaixar um teste.

UPDATE TIPO_CONJUNTO SET tip_formatos = 'SHP,CSV,GEOJSON' WHERE tip_codigo = 'AREA_PROTEGIDA';
UPDATE TIPO_CONJUNTO SET tip_formatos = 'SHP,GEOJSON'     WHERE tip_codigo = 'DESMATAMENTO';
UPDATE TIPO_CONJUNTO SET tip_formatos = 'CSV,SHP'         WHERE tip_codigo = 'FOCO_CALOR';

COMMIT;
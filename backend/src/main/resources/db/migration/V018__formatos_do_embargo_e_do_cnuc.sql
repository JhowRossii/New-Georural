-- Formatos aceitos: duas correcoes com evidencia em arquivo real.
--
-- EMBARGO declarava SHP e CSV. O IBAMA publica os termos de embargo
-- tambem em GeoJSON, em dadosabertos.ibama.gov.br/dataset/termos-de-embargo.
--
-- AREA_PROTEGIDA declarava so SHP. O MMA publica o CNUC em SHP e em
-- CSV (cnuc_2025_03.csv), e o CSV e justamente o que entra mais rapido.
--
-- Os outros oito tipos batem com a fonte e nao sao tocados. Duas
-- declaracoes ficam como PERGUNTA, nao como correcao, porque nao ha
-- evidencia nem a favor nem contra: o GPKG do IMOVEL_RURAL e o TIF do
-- VEGETACAO_NATIVA. Aceitar um formato que a fonte nunca manda e
-- inofensivo; tira-lo sem base seria chute.

UPDATE TIPO_CONJUNTO SET tip_formatos = 'SHP,CSV,GEOJSON' WHERE tip_codigo = 'EMBARGO';
UPDATE TIPO_CONJUNTO SET tip_formatos = 'SHP,CSV'         WHERE tip_codigo = 'AREA_PROTEGIDA';

COMMIT;
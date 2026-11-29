-- =====================================================================
-- V012 - O esquema esperado de cada tipo de conjunto
--
-- Divida da US#06 que vence aqui. O tip_esquema sai de ARQUIVO REAL de
-- cada fonte, lido campo por campo, nao de documentacao. O levantamento
-- esta em claude/fontes-de-dados-reais.md.
--
-- A tabela QUARENTENA nao esta nesta migracao de proposito: pela D6 do
-- marco zero, coluna nao nasce sem quem escreve e quem le, e o escritor
-- da quarentena vem na V013, junto dela. O leitor do tip_esquema, ao
-- contrario, vem com esta: e o LeitorDeEsquema.
-- =====================================================================

-- ---------------------------------------------------------------------
-- O esquema esperado de cada tipo, dos arquivos reais.
--
-- Os dominios de valor vao SEM ACENTO e em maiusculas de proposito: o
-- validador normaliza os dois lados antes de comparar, porque as fontes
-- divergem na grafia do mesmo valor -- "GUARATUBA" no INPE e
-- "Coronel Domingos Soares" no CAR, "PARANA" e "Parana" e "PR". A
-- mensagem de erro mostra o valor original, nao o normalizado.
-- ---------------------------------------------------------------------

-- IMOVEL_RURAL: Pacote do SICAR, camada Area_do_Imovel. Duas linhas por imovel:
-- a area do imovel e a area liquida. Somar as duas dobra a area.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"Area_do_Imovel","obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"recibo","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":254},{"nome":"tema","tipo":"TEXTO","obrigatorio":true,"dominio":["AREA DO IMOVEL","AREA LIQUIDA DO IMOVEL"]},{"nome":"area","tipo":"NUMERO","obrigatorio":true,"minimo":0,"unidade":"HECTARE"},{"nome":"municipio","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":254},{"nome":"estado","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":254},{"nome":"modfiscais","tipo":"NUMERO","obrigatorio":false,"minimo":0}]}]}'
 WHERE tip_codigo = 'IMOVEL_RURAL';

-- RESERVA_LEGAL: Pacote do SICAR, camada Reserva_Legal.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"Reserva_Legal","obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"recibo","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":254},{"nome":"tema","tipo":"TEXTO","obrigatorio":true,"dominio":["RESERVA LEGAL PROPOSTA","AREA DE RESERVA LEGAL TOTAL"]},{"nome":"area","tipo":"NUMERO","obrigatorio":true,"minimo":0,"unidade":"HECTARE"}]}]}'
 WHERE tip_codigo = 'RESERVA_LEGAL';

-- VEGETACAO_NATIVA: Vem de duas fontes: a camada Cobertura_do_Solo do CAR (vetor) e
-- a classe 100 do raster do PRODES.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"Cobertura_do_Solo","obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"recibo","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":254},{"nome":"tema","tipo":"TEXTO","obrigatorio":true,"dominio":["AREA CONSOLIDADA","AREA NAO CLASSIFICADA","REMANESCENTE DE VEGETACAO NATIVA"]},{"nome":"area","tipo":"NUMERO","obrigatorio":true,"minimo":0,"unidade":"HECTARE"}]}],"classesDePixel":{"100":"VEGETACAO NATIVA","91":"HIDROGRAFIA"}}'
 WHERE tip_codigo = 'VEGETACAO_NATIVA';

-- MUNICIPIO: Malha municipal do IBGE. CD_MUN e a unica chave confiavel para
-- cruzar municipio entre fontes.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"Municipios","obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"CD_MUN","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":7,"formato":"^[0-9]{7}$"},{"nome":"NM_MUN","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":100},{"nome":"CD_UF","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":2,"formato":"^[0-9]{2}$"},{"nome":"NM_UF","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":50},{"nome":"SIGLA_UF","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":2},{"nome":"AREA_KM2","tipo":"NUMERO","obrigatorio":true,"minimo":0,"unidade":"KM2"}]}]}'
 WHERE tip_codigo = 'MUNICIPIO';

-- AREA_PROTEGIDA: CNUC do MMA. Atencao: ha_total vem como TEXTO no DBF da fonte.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"shp_cnuc_pol","obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"cd_cnuc","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":80},{"nome":"nome_uc","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":121},{"nome":"esfera","tipo":"TEXTO","obrigatorio":true,"dominio":["FEDERAL","ESTADUAL","MUNICIPAL"]},{"nome":"grupo","tipo":"TEXTO","obrigatorio":true,"dominio":["PROTECAO INTEGRAL","USO SUSTENTAVEL"]},{"nome":"categoria","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":80},{"nome":"uf","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":80},{"nome":"municipio","tipo":"TEXTO","obrigatorio":false,"tamanhoMaximo":254},{"nome":"ha_total","tipo":"NUMERO_EM_TEXTO","obrigatorio":true,"minimo":0,"unidade":"HECTARE","observacao":"A fonte declara este campo como texto no DBF."}]}]}'
 WHERE tip_codigo = 'AREA_PROTEGIDA';

-- EMBARGO: IBAMA. camposSensiveis trava cpf_cnpj_e e nome_embar: eles ficam
-- na zona bruta e nao saem dela (decisao D-US08.1). Os limites de
-- coordenada aqui barram os 16.224 registros invalidos da fonte.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"adm_embargos_ibama_a","obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":["cpf_cnpj_e","nome_embar"],"camposDeCoordenada":{"longitude":"num_long_1","latitude":"num_lati_1"},"campos":[{"nome":"num_tad","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":10},{"nome":"uf","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":2},{"nome":"cod_munici","tipo":"NUMERO","obrigatorio":true,"minimo":1000000,"maximo":9999999,"observacao":"Codigo do municipio no IBGE. E por aqui que o cruzamento passa."},{"nome":"municipio","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":32},{"nome":"num_long_1","tipo":"NUMERO","obrigatorio":true,"minimo":-74.5,"maximo":-33.5},{"nome":"num_lati_1","tipo":"NUMERO","obrigatorio":true,"minimo":-34.5,"maximo":5.6},{"nome":"qtd_area_e","tipo":"NUMERO","obrigatorio":false,"minimo":0,"unidade":"HECTARE"},{"nome":"dat_embarg","tipo":"DATA","obrigatorio":false}]}]}'
 WHERE tip_codigo = 'EMBARGO';

-- FOCO_CALOR: INPE, CSV. aparaEspacos porque a fonte entrega " -25.891960 ".
-- O fuso de data_pas NAO esta declarado pela fonte; nao converter
-- antes de confirmar.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"focos","obrigatoria":true,"geometrias":["PONTO"],"camposSensiveis":[],"separador":",","aparaEspacos":true,"camposDeCoordenada":{"longitude":"lon","latitude":"lat"},"campos":[{"nome":"id_bdq","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":20},{"nome":"lat","tipo":"NUMERO","obrigatorio":true,"minimo":-34.5,"maximo":5.6},{"nome":"lon","tipo":"NUMERO","obrigatorio":true,"minimo":-74.5,"maximo":-33.5},{"nome":"data_pas","tipo":"DATA_HORA","obrigatorio":true,"formato":"yyyy-MM-dd HH:mm:ss","observacao":"A fonte nao declara o fuso. Nao converter antes de confirmar no INPE."},{"nome":"estado","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":50},{"nome":"municipio","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":100},{"nome":"bioma","tipo":"TEXTO","obrigatorio":false,"tamanhoMaximo":50}]}]}'
 WHERE tip_codigo = 'FOCO_CALOR';

-- DESMATAMENTO: PRODES. A fonte entrega GeoTIFF; classesDePixel traz o dominio
-- completo das 42 classes, lido do .qml que acompanha o raster.
UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"yearly_deforestation","obrigatoria":false,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"class_name","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":60},{"nome":"year","tipo":"NUMERO","obrigatorio":true,"minimo":2000,"maximo":2100},{"nome":"area_km","tipo":"NUMERO","obrigatorio":false,"minimo":0,"unidade":"KM2"}]}],"classesDePixel":{"0":"d2000","2":"d2002","4":"d2004","5":"d2005","6":"d2006","7":"d2007","8":"d2008","9":"d2009","10":"d2010","11":"d2011","12":"d2012","13":"d2013","14":"d2014","15":"d2015","16":"d2016","17":"d2017","18":"d2018","19":"d2019","20":"d2020","21":"d2021","22":"d2022","23":"d2023","24":"d2024","25":"d2025","50":"r2010","51":"r2011","52":"r2012","53":"r2013","54":"r2014","55":"r2015","56":"r2016","57":"r2017","58":"r2018","59":"r2019","60":"r2020","61":"r2021","62":"r2022","63":"r2023","64":"r2024","65":"r2025","91":"HIDROGRAFIA","100":"VEGETACAO NATIVA"}}'
 WHERE tip_codigo = 'DESMATAMENTO';

-- APP e BIOMA ficam com tip_esquema nulo, e isso e deliberado: nao ha
-- arquivo real dessas duas em maos. Declarar campo que nunca foi visto
-- seria inventar esquema, e o metodo do projeto proibe. A divida esta
-- registrada em claude/plano-us08-quarentena.md com dono.

-- O DESMATAMENTO declarava SHP,GEOJSON, e a fonte entrega GeoTIFF. Os
-- tres passam a valer: o PRODES publica raster e vetorial, e recorte de
-- terceiro costuma vir em GeoJSON.
UPDATE TIPO_CONJUNTO SET tip_formatos = 'SHP,GEOJSON,TIF'
 WHERE tip_codigo = 'DESMATAMENTO';

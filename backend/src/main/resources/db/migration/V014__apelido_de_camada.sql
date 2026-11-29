-- Reconhecimento de camada por apelido.
--
-- O casamento por nome exato so funcionava para metade das fontes.
-- SICAR e IBAMA batizam o shapefile pelo que a camada E, e o nome vale
-- entre versoes: Area_do_Imovel.shp, Reserva_Legal.shp,
-- Cobertura_do_Solo.shp, adm_embargos_ibama_a.shp
-- IBGE, MMA e INPE batizam pelo que o extrato E, com estado, ano e mes
-- dentro do nome, que muda a cada publicacao:
--     PR_Municipios_2025.shp        esperava "Municipios"
--     shp_cnuc_2024_10_pol.shp      esperava "shp_cnuc_pol"
--     focos_br_pr_ref_2024.csv      esperava "focos"
-- Nesses tres, a camada obrigatoria nunca era encontrada e a validacao
-- parava em CAMADA_AUSENTE sem olhar um registro.
--
-- apelidos: a camada e reconhecida quando TODOS os fragmentos aparecem
-- no nome. Os dois fragmentos do CNUC separam o poligono do ponto:
-- shp_cnuc_2024_10_pt tem "shp_cnuc" mas nao tem "_pol".
--
-- O DESMATAMENTO ganha a camada do raster. O esquema declarava so o
-- vetor yearly_deforestation, mas o PRODES entrega
-- prodes_brasil_2025_v20261020.tif -- sem a camada, o raster era
-- ignorado em silencio e as 42 classes de pixel nunca eram conferidas.

UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"focos","apelidos":["focos"],"obrigatoria":true,"geometrias":["PONTO"],"camposSensiveis":[],"separador":",","aparaEspacos":true,"camposDeCoordenada":{"longitude":"lon","latitude":"lat"},"campos":[{"nome":"id_bdq","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":20},{"nome":"lat","tipo":"NUMERO","obrigatorio":true,"minimo":-34.5,"maximo":5.6},{"nome":"lon","tipo":"NUMERO","obrigatorio":true,"minimo":-74.5,"maximo":-33.5},{"nome":"data_pas","tipo":"DATA_HORA","obrigatorio":true,"formato":"yyyy-MM-dd HH:mm:ss","observacao":"A fonte nao declara o fuso. Nao converter antes de confirmar no INPE."},{"nome":"estado","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":50},{"nome":"municipio","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":100},{"nome":"bioma","tipo":"TEXTO","obrigatorio":false,"tamanhoMaximo":50}]}]}'
 WHERE tip_codigo = 'FOCO_CALOR';

UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"Municipios","apelidos":["municipios"],"obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"CD_MUN","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":7,"formato":"^[0-9]{7}$"},{"nome":"NM_MUN","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":100},{"nome":"CD_UF","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":2,"formato":"^[0-9]{2}$"},{"nome":"NM_UF","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":50},{"nome":"SIGLA_UF","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":2},{"nome":"AREA_KM2","tipo":"NUMERO","obrigatorio":true,"minimo":0,"unidade":"KM2"}]}]}'
 WHERE tip_codigo = 'MUNICIPIO';

UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"shp_cnuc_pol","apelidos":["shp_cnuc","_pol"],"obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"cd_cnuc","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":80},{"nome":"nome_uc","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":121},{"nome":"esfera","tipo":"TEXTO","obrigatorio":true,"dominio":["FEDERAL","ESTADUAL","MUNICIPAL"]},{"nome":"grupo","tipo":"TEXTO","obrigatorio":true,"dominio":["PROTECAO INTEGRAL","USO SUSTENTAVEL"]},{"nome":"categoria","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":80},{"nome":"uf","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":80},{"nome":"municipio","tipo":"TEXTO","obrigatorio":false,"tamanhoMaximo":254},{"nome":"ha_total","tipo":"NUMERO_EM_TEXTO","obrigatorio":true,"minimo":0,"unidade":"HECTARE","observacao":"A fonte declara este campo como texto no DBF."}]}]}'
 WHERE tip_codigo = 'AREA_PROTEGIDA';

UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"yearly_deforestation","apelidos":["yearly_deforestation"],"obrigatoria":false,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"class_name","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":60},{"nome":"year","tipo":"NUMERO","obrigatorio":true,"minimo":2000,"maximo":2100},{"nome":"area_km","tipo":"NUMERO","obrigatorio":false,"minimo":0,"unidade":"KM2"}]},{"nome":"prodes_brasil","apelidos":["prodes"],"obrigatoria":false,"geometrias":["RASTER"],"camposSensiveis":[],"campos":[]}],"classesDePixel":{"0":"d2000","2":"d2002","4":"d2004","5":"d2005","6":"d2006","7":"d2007","8":"d2008","9":"d2009","10":"d2010","11":"d2011","12":"d2012","13":"d2013","14":"d2014","15":"d2015","16":"d2016","17":"d2017","18":"d2018","19":"d2019","20":"d2020","21":"d2021","22":"d2022","23":"d2023","24":"d2024","25":"d2025","50":"r2010","51":"r2011","52":"r2012","53":"r2013","54":"r2014","55":"r2015","56":"r2016","57":"r2017","58":"r2018","59":"r2019","60":"r2020","61":"r2021","62":"r2022","63":"r2023","64":"r2024","65":"r2025","91":"HIDROGRAFIA","100":"VEGETACAO NATIVA"}}'
 WHERE tip_codigo = 'DESMATAMENTO';

COMMIT;
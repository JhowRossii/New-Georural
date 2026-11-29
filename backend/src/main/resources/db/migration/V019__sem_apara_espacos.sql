-- Remove aparaEspacos do esquema.
--
-- O campo era declarado no record CamadaEsperada como boolean
-- primitivo e NAO tinha nenhum leitor -- violacao da D6 do marco zero
-- que passou despercebida. O estrago foi grande e silencioso: 8 das 9
-- camadas nao declaravam a chave, o Jackson nao mapeia ausente para
-- primitivo, e o esquema desses 8 tipos NUNCA carregava. A validacao
-- entao dizia "o tipo X ainda nao tem esquema declarado", que apontava
-- para a causa errada e custou horas.
--
-- O FOCO_CALOR era o unico que declarava a chave, e por isso o unico
-- cujo esquema funcionava. Tirando-a daqui e do record, os nove
-- passam a carregar.
--
-- O separador continua: esse TEM leitor, no ColetorDeFeicoes.

UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"focos","apelidos":["focos"],"obrigatoria":true,"geometrias":["PONTO"],"camposSensiveis":[],"separador":",","camposDeCoordenada":{"longitude":"lon","latitude":"lat"},"campos":[{"nome":"id_bdq","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":20},{"nome":"lat","tipo":"NUMERO","obrigatorio":true,"minimo":-34.5,"maximo":5.6},{"nome":"lon","tipo":"NUMERO","obrigatorio":true,"minimo":-74.5,"maximo":-33.5},{"nome":"data_pas","tipo":"DATA_HORA","obrigatorio":true,"formato":"yyyy-MM-dd HH:mm:ss","observacao":"A fonte nao declara o fuso. Nao converter antes de confirmar no INPE."},{"nome":"estado","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":50},{"nome":"municipio","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":100},{"nome":"bioma","tipo":"TEXTO","obrigatorio":false,"tamanhoMaximo":50}]}]}'
 WHERE tip_codigo = 'FOCO_CALOR';

COMMIT;
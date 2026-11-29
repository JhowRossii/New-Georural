-- O esquema do tipo APP, lido do pacote real do SICAR.
--
-- Campos conferidos no DBF de PR-4118204-FE56379A9A5C45448E6491E274B69264
-- (Paranagua): recibo C(254), area N(33,31), tema C(254). E a mesma
-- forma das outras camadas do CAR.
--
-- O "tema" fica SEM dominio fechado, de proposito. O SICAR nomeia a APP
-- pelo que a protege, e o vocabulario e aberto: "APP Total", "APP de
-- Rios ate 10 metros", "APP em area de Vegetacao Nativa", "APP em area
-- antropizada nao declarada como area consolidada", "Curso d'agua
-- natural de ate 10 metros" -- e varia com a largura do curso, o tipo
-- de nascente, a declividade. Fechar a lista a partir de UM pacote
-- reprovaria dado valido de outro imovel.
--
-- Quem precisa escolher tema e o calculo do IAPP, e la isso e
-- argumento da chamada, nao constante escondida.

UPDATE TIPO_CONJUNTO SET tip_esquema = '{"versao":1,"srsAceitos":[4674],"limites":{"lonMin":-74.5,"lonMax":-33.5,"latMin":-34.5,"latMax":5.6},"camadas":[{"nome":"Area_de_Preservacao_Permanente","obrigatoria":true,"geometrias":["POLIGONO"],"camposSensiveis":[],"campos":[{"nome":"recibo","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":254},{"nome":"tema","tipo":"TEXTO","obrigatorio":true,"tamanhoMaximo":254},{"nome":"area","tipo":"NUMERO","obrigatorio":true,"minimo":0,"unidade":"HECTARE"}]}]}'
 WHERE tip_codigo = 'APP';

COMMIT;
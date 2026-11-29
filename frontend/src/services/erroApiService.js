// O back responde todo erro com o envelope ErroResposta, que carrega o
// codigo de correlacao da requisicao. O mesmo codigo esta na linha do
// log do back. Mostrar ele na tela e o que liga uma ponta na outra: a
// pessoa le o codigo, voce procura no log e acha exatamente a
// requisicao dela.

export function codigoDeCorrelacao(erro) {
  const doEnvelope = erro?.response?.data?.correlacao
  if (typeof doEnvelope === 'string' && doEnvelope.trim()) {
    return doEnvelope.trim()
  }

  // Erro que nao passou pelo tratador (um 502 do proxy, por exemplo)
  // ainda traz o cabecalho, que o filtro de correlacao sempre escreve.
  const doCabecalho = erro?.response?.headers?.['x-correlacao']
  return typeof doCabecalho === 'string' && doCabecalho.trim()
    ? doCabecalho.trim()
    : null
}

function textoDoErro(erro) {
  const dados = erro?.response?.data

  for (const campo of [dados?.mensagem, dados?.message]) {
    if (typeof campo === 'string' && campo.trim()) return campo.trim()
  }

  if (erro?.code === 'ECONNABORTED') {
    return 'O servidor demorou mais de 30 segundos para responder.'
  }

  if (erro?.request && !erro.response) {
    return 'Não foi possível falar com o servidor. Verifique se o back-end está no ar.'
  }

  const status = erro?.response?.status

  if (status === 401) return 'Sua sessão expirou. Entre de novo.'
  if (status === 403) return 'Seu perfil não permite esta ação.'
  if (status === 404) return 'O registro não foi encontrado no servidor.'
  if (status === 409) return 'Esse cadastro conflita com um que já existe.'
  if (status >= 500) return 'O servidor não conseguiu concluir a operação.'

  return erro?.message?.trim() || 'Não foi possível concluir a operação.'
}

// Erro de validacao nascido no proprio front nao tem correlacao: nao
// houve requisicao. Entra como esta.
export function mensagemDeErro(erro) {
  if (erro?.validacao) return erro.message

  const texto = textoDoErro(erro)
  const codigo = codigoDeCorrelacao(erro)

  return codigo ? `${texto} (código ${codigo})` : texto
}

import api from './api'

import {
  texto,
  validarId,
  validarCampo,
  exigirFormularioValido,
} from './cadastroService'

// Os quatro valores sao os mesmos do CHECK ck_fonte_esfera. Se um dia
// entrar um quinto no banco, ele entra aqui tambem -- e o back recusa
// qualquer outro, entao a tela nao consegue inventar valor.
export const esferasFonte = [
  { valor: 'FEDERAL', nome: 'Federal' },
  { valor: 'ESTADUAL', nome: 'Estadual' },
  { valor: 'MUNICIPAL', nome: 'Municipal' },
  { valor: 'PRIVADA', nome: 'Privada' },
]

export function rotuloEsfera(valor) {
  return esferasFonte.find((item) => item.valor === valor)?.nome ?? '—'
}

export function criarFormularioFonte(fonte = null) {
  return {
    id: fonte?.id ?? null,
    nome: fonte?.nome ?? '',
    sigla: fonte?.sigla ?? '',
    esfera: fonte?.esfera ?? '',
    url: fonte?.url ?? '',
  }
}

// A URL e opcional: nem toda fonte publica num endereco so. Mas se
// vier, tem que ser um endereco de verdade -- guardar lixo aqui seria
// documentar origem errada, que e justamente o que a US quer evitar.
function validarUrl(erros, valor) {
  const endereco = texto(valor)
  if (!endereco) return

  if (endereco.length > 500) {
    erros.url = 'Utilize no máximo 500 caracteres.'
    return
  }

  try {
    const url = new URL(endereco)

    if (!['http:', 'https:'].includes(url.protocol) || !url.hostname) {
      throw new Error('protocolo')
    }

    if (url.username || url.password) {
      erros.url = 'Não inclua usuário e senha no endereço.'
    }
  } catch {
    erros.url = 'Informe um endereço começando com http:// ou https://.'
  }
}

export function validarFonte(dados, fontes = [], id = null) {
  const erros = {}

  validarCampo(erros, 'nome', dados.nome, 120, true)
  validarCampo(erros, 'sigla', dados.sigla, 20, true)

  if (!esferasFonte.some((item) => item.valor === dados.esfera)) {
    erros.esfera = 'Selecione a esfera da fonte.'
  }

  validarUrl(erros, dados.url)

  // uk_fonte_nome e o que o banco garante. Conferir aqui tambem evita
  // mandar o usuario bater num 409 para descobrir.
  const nome = texto(dados.nome).toLocaleLowerCase('pt-BR')

  if (
    nome &&
    fontes.some(
      (fonte) =>
        String(fonte.id) !== String(id) &&
        texto(fonte.nome).toLocaleLowerCase('pt-BR') === nome,
    )
  ) {
    erros.nome = 'Já existe uma fonte cadastrada com esse nome.'
  }

  return erros
}

export function prepararFonte(dados, fontes = []) {
  exigirFormularioValido(validarFonte(dados, fontes, dados.id))

  return {
    nome: texto(dados.nome),
    sigla: texto(dados.sigla).toUpperCase(),
    esfera: dados.esfera,
    url: texto(dados.url) || null,
  }
}

export function adaptarFonte(dado) {
  if (!dado || typeof dado.ativa !== 'boolean') {
    throw new Error('A API retornou uma fonte inválida.')
  }

  return {
    id: validarId(dado.id),
    nome: texto(dado.nome),
    sigla: texto(dado.sigla),
    esfera: texto(dado.esfera),
    url: dado.url ?? null,
    ativa: dado.ativa,
    cadastradaPor: texto(dado.cadastradaPor) || '—',
    cadastradaEm: dado.cadastradaEm ?? null,
  }
}

export const fonteService = {
  async listar({ signal } = {}) {
    const { data } = await api.get('/api/v1/fontes', { signal })

    if (!Array.isArray(data?.itens)) {
      throw new Error('A API retornou uma lista de fontes inválida.')
    }

    return data.itens.map(adaptarFonte)
  },

  async salvar(dados, fontes = []) {
    const corpo = prepararFonte(dados, fontes)

    const { data } = dados.id == null
      ? await api.post('/api/v1/fontes', corpo)
      : await api.put(`/api/v1/fontes/${validarId(dados.id)}`, corpo)

    return adaptarFonte(data)
  },

  async alterarSituacao(fonte) {
    const { data } = await api.patch(
      `/api/v1/fontes/${validarId(fonte.id)}/situacao`,
      { ativa: !fonte.ativa },
    )

    return adaptarFonte(data)
  },
}

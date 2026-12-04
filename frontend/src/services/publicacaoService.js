import api from './api'

import {
  mensagemErroPublicacao,
  requisicaoPublicacaoCancelada,
} from './publicacaoErroService'

export {
  requisicaoPublicacaoCancelada,
} from './publicacaoErroService'

const alteracoes = new Set()

export function validarIdPublicacao(valor) {
  if (
    typeof valor === 'number' &&
    !Number.isSafeInteger(valor)
  ) {
    throw new Error('O identificador informado é inválido.')
  }

  const id = String(valor ?? '').trim()

  if (!/^[1-9]\d*$/.test(id)) {
    throw new Error('Informe um identificador válido.')
  }

  return id
}

function objeto(valor) {
  return (
    valor &&
    typeof valor === 'object' &&
    !Array.isArray(valor)
  )
}

async function executar(operacao, contexto) {
  try {
    return await operacao()
  } catch (erro) {
    if (requisicaoPublicacaoCancelada(erro)) {
      throw erro
    }

    throw new Error(
      mensagemErroPublicacao(erro, contexto),
      { cause: erro },
    )
  }
}

// Leitura tolerante: o QualidadeResponse da API nova nao foi conferido
// contra a API no ar, e campo faltando nao pode derrubar a conferencia.
function numeroOuZero(valor) {
  const n = Number(valor)
  return Number.isFinite(n) ? n : 0
}

function adaptarQualidade(dados, id) {
  if (!objeto(dados)) {
    throw new Error('O backend retornou um relatório de qualidade inválido.')
  }

  const regras = Array.isArray(dados.regras) ? dados.regras : []

  return {
    ...dados,
    versaoId: id,
    aprovado: dados.aprovado === true,
    statusValidacao: dados.statusValidacao ?? dados.situacao ?? 'NAO_INFORMADO',
    totalRegistros: numeroOuZero(dados.totalRegistros ?? dados.registros),
    registrosValidos: numeroOuZero(dados.registrosValidos ?? dados.aprovados),
    registrosInvalidos: numeroOuZero(dados.registrosInvalidos ?? dados.reprovados),
    registrosEmQuarentena: numeroOuZero(dados.registrosEmQuarentena ?? dados.quarentena),
    percentualAprovacao: numeroOuZero(dados.percentualAprovacao),
    motivosReprovacao: Array.isArray(dados.motivosReprovacao) ? dados.motivosReprovacao : [],
    regras,
    regrasVioladas: regras
      .filter((regra) => regra?.aprovada === false)
      .map((regra) => ({
        nomeRegra: regra.nomeRegra ?? regra.nome ?? 'Regra',
        tipo: regra.tipo ?? '',
        severidade: regra.severidade ?? '',
        quantidade: numeroOuZero(regra.registrosAfetados),
      })),
  }
}

function adaptarVersao(dados, id) {
  if (!objeto(dados) || String(dados.id) !== id || typeof dados.situacao !== 'string') {
    throw new Error(
      'O servidor respondeu sem uma confirmação válida. Confira a situação da versão antes de reenviar.',
    )
  }

  if (dados.situacao !== 'VIGENTE' || !dados.dataPublicacao) {
    throw new Error(
      'O servidor respondeu, mas a versão não ficou vigente. Confira antes de repetir.',
    )
  }

  return {
    ...dados,
    id,
    conjuntoId: dados.conjuntoId == null ? null : String(dados.conjuntoId),
    execucaoId: dados.execucaoId == null ? null : String(dados.execucaoId),
  }
}

export const publicacaoService = {
  listarVersoes({ situacao, signal } = {}) {
    return executar(async () => {
      const { data } = await api.get('/api/v1/versoes', { signal })
      const itens = Array.isArray(data?.itens) ? data.itens : data

      if (!Array.isArray(itens)) {
        throw new Error('O backend retornou uma lista de versões inválida.')
      }

      // A rota nao filtra por situacao; o recorte fica aqui.
      return itens
        .filter((item) => !situacao || item.situacao === situacao)
        .map((item) => ({ ...item, id: validarIdPublicacao(item.id ?? item.versaoId) }))
    }, 'versoes')
  },

  // Agora e por VERSAO, nao por execucao.
  consultarQualidade(versaoId, { signal } = {}) {
    return executar(async () => {
      const id = validarIdPublicacao(versaoId)
      const { data } = await api.get(`/api/v1/versoes/${id}/qualidade`, { signal, timeout: 30000 })
      return adaptarQualidade(data, id)
    }, 'conferencia')
  },

  // Publicar e a unica acao. Nao existe reprovar na API nova, e nem
  // deve existir: publicacao e imutavel e nao se desfaz.
  publicar(versaoId) {
    return executar(async () => {
      const id = validarIdPublicacao(versaoId)

      if (alteracoes.has(id)) {
        throw new Error('Já existe uma solicitação em andamento para esta versão.')
      }

      alteracoes.add(id)

      try {
        const { data } = await api.post(`/api/v1/versoes/${id}/publicar`, null, { timeout: 60000 })
        return adaptarVersao(data, id)
      } finally {
        alteracoes.delete(id)
      }
    }, 'publicacao')
  },
}
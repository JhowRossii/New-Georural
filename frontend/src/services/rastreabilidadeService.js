import api from './api'

const ZONAS = [
  'BRUTA',
  'QUARENTENA',
  'TRATADA',
  'PUBLICADA',
]

const STATUS = [
  'done',
  'atual',
  'ressalva',
  'pendente',
]

const NOMES_STATUS = {
  done: 'Concluída',
  atual: 'Em andamento',
  ressalva: 'Com ressalva',
  pendente: 'Pendente',
}

function validarId(valor) {
  const id = String(valor ?? '').trim()

  if (
    !/^[1-9]\d*$/.test(id) ||
    (
      typeof valor === 'number' &&
      !Number.isSafeInteger(valor)
    )
  ) {
    throw new Error('Informe um identificador válido.')
  }

  return id
}

function formatarData(valor) {
  if (!valor) return 'Não informada'

  const data = new Date(valor)

  return Number.isNaN(data.getTime())
    ? String(valor)
    : data.toLocaleString('pt-BR', {
        dateStyle: 'short',
        timeStyle: 'short',
      })
}

function validarObjeto(valor) {
  if (!valor || typeof valor !== 'object' || Array.isArray(valor)) {
    throw new Error('A API retornou uma trajetória inválida.')
  }

  return valor
}

function normalizarArquivo(dado, conjuntoId, conjuntoNome) {
  validarObjeto(dado)

  const id = validarId(dado.arquivoId)

  if (!Array.isArray(dado.passagens)) {
    throw new Error('O arquivo não possui uma lista válida de passagens.')
  }

  const zonas = new Set()

  const passagens = dado.passagens.map(passagem => {
    validarObjeto(passagem)

    if (
      !ZONAS.includes(passagem.zona) ||
      !STATUS.includes(passagem.status) ||
      zonas.has(passagem.zona)
    ) {
      throw new Error('O arquivo contém passagens inválidas ou repetidas.')
    }

    zonas.add(passagem.zona)

    return {
      ...passagem,
      count: passagem.contagem ?? '',
      obs: passagem.observacao ?? '',
    }
  })

  if (
    dado.zonaAtual != null &&
    !ZONAS.includes(dado.zonaAtual)
  ) {
    throw new Error('O arquivo possui uma zona atual inválida.')
  }

  const eventos = passagens
    .filter(passagem => passagem.quando != null)
    .map(passagem => ({
      chave: `${id}:${passagem.zona}`,
      arquivoNome: dado.nome,
      zona: passagem.zona,
      tipo: 'Passagem de zona',
      status: NOMES_STATUS[passagem.status],
      dataHora: passagem.quando,
      descricao: passagem.observacao ?? '',
      contagem: passagem.contagem ?? '',
      titulo: `${passagem.zona} · ${NOMES_STATUS[passagem.status]}`,
      dataFormatada: formatarData(passagem.quando),
    }))

  return {
    ...dado,
    id,
    conjuntoId,
    conjuntoNome,
    passagens,
    eventos,
  }
}

export function normalizarTrajetoria(dados) {
  validarObjeto(dados)

  const conjuntoId = validarId(dados.conjuntoId)
  const conjuntoNome = String(dados.conjuntoNome ?? '')

  if (!Array.isArray(dados.arquivos)) {
    throw new Error('A API retornou uma lista de arquivos inválida.')
  }

  const arquivos = dados.arquivos.map(arquivo =>
    normalizarArquivo(arquivo, conjuntoId, conjuntoNome),
  )

  if (new Set(arquivos.map(arquivo => arquivo.id)).size !== arquivos.length) {
    throw new Error('A API retornou arquivos repetidos.')
  }

  return {
    ...dados,
    conjuntoId,
    conjuntoNome,
    arquivos,
  }
}

export function prepararDetalheEvento(evento) {
  return [
    {
      titulo: 'Arquivo',
      valor: evento.arquivoNome || 'Não informado',
    },
    {
      titulo: 'Zona',
      valor: evento.zona || 'Não informada',
    },
    {
      titulo: 'Data',
      valor: formatarData(evento.dataHora),
    },
    {
      titulo: 'Situação',
      valor: evento.status || 'Não informada',
    },
    {
      titulo: 'Contagem',
      valor: evento.contagem || 'Não informada',
    },
    {
      titulo: 'Observação',
      valor: evento.descricao || 'Sem observação.',
    },
  ]
}

const ORDEM_ZONAS = ['BRUTA', 'QUARENTENA', 'TRATADA', 'PUBLICADA']

// US#33. Nao existe /trajetoria-conjuntos. A trajetoria vem do proprio
// arquivo: GET /api/v1/arquivos/{id} devolve "trajetoria", a lista de
// movimentacoes entre zonas. As quatro zonas sao montadas aqui: as que
// tem movimentacao viraram passagem, as outras ficam pendentes.
function montarPassagens(trajetoria) {
  const porZona = new Map()

  for (const m of trajetoria ?? []) {
    if (ORDEM_ZONAS.includes(m.zona)) porZona.set(m.zona, m)
  }

  const ultima = ORDEM_ZONAS.filter((z) => porZona.has(z)).at(-1)

  return ORDEM_ZONAS.map((zona) => {
    const m = porZona.get(zona)

    if (!m) return { zona, status: 'pendente', quando: null, contagem: '', count: '', observacao: '', obs: '' }

    const status = zona === 'QUARENTENA' ? 'ressalva' : zona === ultima ? 'atual' : 'done'

    return {
      zona,
      status,
      quando: m.ocorridoEm ?? null,
      contagem: m.registros ?? '',
      count: m.registros ?? '',
      observacao: m.detalhe ?? '',
      obs: m.detalhe ?? '',
      responsavel: m.responsavel ?? '',
    }
  })
}

export const rastreabilidadeService = {
  async listarConjuntos({ signal } = {}) {
    const { data } = await api.get('/api/v1/conjuntos', { signal, params: { tamanho: 200 } })
    const itens = Array.isArray(data?.itens) ? data.itens : data

    if (!Array.isArray(itens)) {
      throw new Error('A API retornou uma lista de conjuntos inválida.')
    }

    return itens.map((item) => ({
      ...item,
      id: validarId(item.id),
      nome: String(item.nome ?? item.rotulo ?? ''),
    }))
  },

  async consultarTrajetoria(conjuntoId, { signal } = {}) {
    const id = validarId(conjuntoId)

    const { data } = await api.get(`/api/v1/conjuntos/${id}/arquivos`, {
      signal,
      params: { tamanho: 50 },
    })

    const resumos = Array.isArray(data?.itens) ? data.itens : []

    // Um detalhe por arquivo, com teto de 50: e onde mora a trajetoria.
    const detalhes = await Promise.all(
      resumos.map((resumo) =>
        api.get(`/api/v1/arquivos/${resumo.id}`, { signal }).then((r) => r.data).catch(() => null),
      ),
    )

    const arquivos = detalhes.filter(Boolean).map((detalhe) => {
      const passagens = montarPassagens(detalhe.trajetoria)

      return {
        arquivoId: detalhe.id,
        id: String(detalhe.id),
        nome: detalhe.nomeOriginal,
        conjuntoId: id,
        conjuntoNome: detalhe.conjuntoNome ?? '',
        zonaAtual: detalhe.zonaAtual ?? null,
        competencia: detalhe.competencia ?? '',
        passagens,
        eventos: passagens
          .filter((p) => p.quando != null)
          .map((p) => ({
            chave: `${detalhe.id}:${p.zona}`,
            arquivoNome: detalhe.nomeOriginal,
            zona: p.zona,
            tipo: 'Passagem de zona',
            status: NOMES_STATUS[p.status],
            dataHora: p.quando,
            descricao: p.observacao,
            contagem: p.contagem,
            titulo: `${p.zona} · ${NOMES_STATUS[p.status]}`,
            dataFormatada: formatarData(p.quando),
          })),
      }
    })

    return {
      conjuntoId: id,
      conjuntoNome: arquivos[0]?.conjuntoNome ?? '',
      arquivos,
    }
  },
}
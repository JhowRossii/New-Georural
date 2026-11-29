import { ErroDeValidacao } from './requisicao'

export function texto(valor) {
  return String(valor ?? '').trim()
}

export function normalizarBusca(valor) {
  return texto(valor)
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLocaleLowerCase('pt-BR')
}

export function validarId(valor) {
  const id = Number(valor)

  if (!Number.isSafeInteger(id) || id <= 0) {
    throw new ErroDeValidacao('Identificador de cadastro inválido.')
  }

  return id
}

export function validarCampo(erros, campo, valor, limite, obrigatorio = true) {
  const dado = texto(valor)

  if (obrigatorio && !dado) {
    erros[campo] = 'Preencha este campo.'
  } else if (dado.length > limite) {
    erros[campo] = `Utilize no máximo ${limite} caracteres.`
  }
}

// Erro de validacao nascido no front nao tem codigo de correlacao,
// porque nao houve requisicao. O tipo e o que diz isso a quem exibe.
export function exigirFormularioValido(erros) {
  const mensagens = Object.values(erros)

  if (mensagens.length) {
    throw new ErroDeValidacao(mensagens.join(' '))
  }
}

// O banco grava tudo em UTC (SYS_EXTRACT_UTC) e a API devolve o
// instante em ISO-8601. Formatar sem converter faz um cadastro das 21h
// aparecer no dia seguinte -- foi um dos defeitos do projeto anterior.
// Sem timeZone explicito, o Intl usa o fuso de quem esta olhando.
const formatoDataHora = new Intl.DateTimeFormat('pt-BR', {
  dateStyle: 'short',
  timeStyle: 'short',
})

const formatoData = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short' })

function instante(valor) {
  if (!valor) return null

  const data = new Date(valor)
  return Number.isNaN(data.getTime()) ? null : data
}

export function formatarDataHora(valor) {
  const data = instante(valor)
  return data ? formatoDataHora.format(data) : '—'
}

export function formatarData(valor) {
  const data = instante(valor)
  return data ? formatoData.format(data) : '—'
}

export function quantidadeConjuntos(fonte, conjuntos) {
  return conjuntos.filter(
    (conjunto) => String(conjunto.fonteId) === String(fonte.id),
  ).length
}

export const PERFIS = Object.freeze(['ADMIN', 'GESTOR', 'OPERADOR', 'ANALISTA', 'AUDITOR'])

const ROTULOS = Object.freeze({
  ADMIN: 'Administrador',
  GESTOR: 'Gestor',
  OPERADOR: 'Operador de dados',
  ANALISTA: 'Analista',
  AUDITOR: 'Auditor',
})

const capacidades = Object.freeze({
  consultar: PERFIS,

  operar: Object.freeze(['ADMIN', 'GESTOR', 'OPERADOR']),

  gerir: Object.freeze(['ADMIN', 'GESTOR']),

  qualidade: Object.freeze(['ADMIN', 'GESTOR', 'OPERADOR', 'AUDITOR']),

  auditar: Object.freeze(['ADMIN', 'AUDITOR']),

  administrar: Object.freeze(['ADMIN']),
})

const permissoesPorRota = Object.freeze({
  // Administração.
  GestaoUsuarios: 'administrar',
  MonitoramentoPlataforma: 'administrar',

  // Operações de ingestão e processamento.
  Ingestao: 'operar',
  ProcessarDados: 'operar',
  ColetaPorApi: 'operar',
  EnvioEmLote: 'operar',

  // Qualidade e tratamento.
  QuarentenaDados: 'qualidade',
  ZonaTratadaDados: 'consultar',
  QualidadeDados: 'consultar',

  // Auditoria e rastreabilidade.
  AuditoriaDados: 'consultar',
  AuditoriaLinhagem: 'auditar',
  Rastreabilidade: 'consultar',

  // Regras e versionamento.
  Regras: 'consultar',
  RegraNovaVersao: 'gerir',
  RegraDetalheVersao: 'consultar',
  RegraCompararVersoes: 'consultar',

  // Catálogo.
  Cadastros: 'consultar',

  // Arquivos.
  ArquivosRecebidos: 'consultar',
  DetalheArquivoRecebido: 'consultar',

  // Consultas e indicadores.
  Imoveis: 'consultar',
  Indicadores: 'consultar',
  MapaIndicadores: 'consultar',
  CompararVersoes: 'consultar',
  ComparacaoMunicipios: 'consultar',

  // Operação e documentação.
  PainelOperacao: 'consultar',
  DocumentacaoApi: 'consultar',
  DownloadResultados: 'consultar',

  // Página de acesso negado.
  SemAcesso: 'consultar',
})

export function rotuloPerfil(perfil) {
  return ROTULOS[perfil] || perfil || ''
}

export function possuiPermissao(perfil, capacidade = 'consultar') {
  if (!PERFIS.includes(perfil)) {
    return false
  }

  if (!Object.hasOwn(capacidades, capacidade)) {
    return false
  }

  return capacidades[capacidade].includes(perfil)
}

export function permissaoRota(nome) {
  if (typeof nome !== 'string' || !Object.hasOwn(permissoesPorRota, nome)) {
    return null
  }

  return permissoesPorRota[nome]
}

export function caminhoRetornoSeguro(valor) {
  if (
    typeof valor !== 'string' ||
    !valor.startsWith('/') ||
    valor.startsWith('//') ||
    /[\\\r\n]/.test(valor)
  ) {
    return '/imoveis'
  }

  try {
    const url = new URL(valor, 'https://georural.local')

    if (url.origin !== 'https://georural.local' || ['/', '/sem-acesso'].includes(url.pathname)) {
      return '/imoveis'
    }

    return url.pathname + url.search + url.hash
  } catch {
    return '/imoveis'
  }
}

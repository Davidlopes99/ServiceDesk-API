export const scenarios = {
  'pt-BR': [
    { title: 'Problema na impressora de teste', description: 'A impressora fictícia do escritório está indisponível.' },
    { title: 'Problema de rede de teste', description: 'A estação fictícia não consegue acessar a rede.' },
  ],
  en: [
    { title: 'Practice printer issue', description: 'The fictional office printer is unavailable.' },
    { title: 'Practice network issue', description: 'The fictional workstation cannot connect to the network.' },
  ],
} as const

export const demoComments = {
  'pt-BR': ['Verifiquei o problema fictício.', 'O problema de teste foi verificado.'],
  en: ['I checked the fictional issue.', 'The test issue has been verified.'],
} as const

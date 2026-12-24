# Changelog

Formato baseado em [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/);
versionamento semântico. Datas em America/Recife.

## [Não lançado]

## [1.4.0] — 2026-12-23

### Adicionado
- Baralho inicial ampliado: 136 → 160 cartões (8 temas × 20), ids
  append-only 137–160 fechando lacunas por tema (pré-teste, crase,
  mol, função afim, competências do ENEM, Primeira Guerra, TPC,
  leptospirose, anamnese), com explicação e 3 etiquetas em todos.
- Portão editorial do baralho (`BaralhoPadraoTest`) e testes diretos
  da busca/sanitização de tags (`TextoBuscaTest`) e do leitor JSON
  próprio (`JsonMinimoTest`).
- Portão de onda (`docs/PORTAO-ONDA.md`), proveniência do conteúdo
  (`docs/CONTEUDO-PROVENIENCIA.md`) e preflight no CI — Onda 0 do
  estudo acervo→app.
- Preflight de qualidade (`scripts/preflight-qualidade.py`, original
  nosso a partir dos portões de QA da casa) e lente do acervo de
  skills/repositórios registrada no estudo de qualidade.
- Prontidão para repositório público: `SECURITY.md`,
  `THIRD_PARTY_NOTICES.md` (fontes OFL 1.1 com copyright dos
  metadados), templates de issue, validação do wrapper no CI e
  estudo profundo de qualidade (`docs/estudo-profundo-qualidade.md`).
- Motor (estudo profundo em `docs/estudo-profundo-motor.md`):
  desempenho graduado de verdade na revisão — quatro botões
  (Errei/Quase/Acertei/Dominei) com o prazo real de cada um;
  calibração por perfil agendando de fato (perfil é política de
  prazo, sem compor juros na estabilidade); confiança não
  declarada registrada honestamente (não vira "declarei 3");
  bordas de precisão corrigidas (retenção de vencido decai do
  vencimento) e `DetectorDuplicados` para quase-duplicados.
- Dados (estudo profundo em `docs/estudo-profundo-dados.md`):
  Room v4 com histórico de revisões evento a evento e
  `notas.tags`, migração explícita 3→4 sem fallback destrutivo;
  desfazer exclusão/resposta; importação completa com relatório
  (JSON v1/v2/v3, CSV/TSV, Anki texto, Markdown com frontmatter,
  `.canvas`); backup v3 com SHA-256 e contagens; busca com
  operadores incluindo notas; wikilinks/backlinks entre notas;
  relacionados por TF-IDF local, tudo no aparelho. Backup em
  nuvem do Android desligado para o app (posse vitalícia; a
  transferência direta entre aparelhos continua) — decisão a
  confirmar por Alexandre.

### Alterado
- Telas/design (estudo profundo em `docs/estudo-profundo-telas.md`):
  diagramação única de página com coluna de leitura de até 640 dp em
  todas as telas; fileiras de botões/números empilham com fonte grande
  ou tela estreita; transição única com direção (empurrar avança,
  voltar recua); entrada escalonada só na primeira visita; haptic uma
  vez por decisão, na medida dela, com tique no limiar do arrasto;
  foco visível em todo tocável sem ripple fora do DS; TalkBack sem
  duplicação (uma parada falada por cartão/linha/campo), papéis
  verdadeiros de rádio/alternância e seções como títulos; abertura
  espera o toque com exploração por toque ligada; contraste de traço
  e etiquetas no tema escuro corrigidos; vazios de Constelações,
  detalhe do tema e Estatísticas com guia e ação; snackbar em papel
  do DS; número de destaque em mono tabular. Da lente do acervo
  (conceitos públicos reescritos do zero): resposta que se revela
  palavra a palavra no tempo certo, aguada com semente do tema,
  modelos de cartão no editor, jornada visual da Virada (7/30/90) e
  câmera nas constelações com pinça e botões equivalentes.

## [1.3.0] — 2026-12-23

### Adicionado
- Seletor de confiança na revisão (1–5, declarado antes de virar,
  sem pré-seleção), com retorno de calibração, prazos previstos
  honestos por confiança, tempo até a primeira virada e trava
  anti-toque-duplo; declaração restaurável após morte do processo.
- Baralho inicial ampliado: 88 → 136 cartões (8 temas × 17),
  ids append-only, explicação e etiquetas em todos.
- Explicabilidade do motor: fatores estruturados cuja soma
  reproduz exatamente o ganho aplicado; margem de erro e
  confiabilidade do perfil; probabilidade regularizada.
- Quatro conquistas novas (mil respostas, cobertura total,
  retorno após pausa, três difíceis dominados).

### Alterado
- Atomicidade: semeadura, importação e Virada gravam tudo ou nada
  (transação Room); legado só limpo após o commit.
- Robustez do motor: teto de 365 dias após o espalhamento,
  NaN/Infinito saneados, relógio extremo sem transbordar,
  determinismo total de desempates, busca multi-termo.
- Design/acessibilidade: esquemas de cor completos, contraste
  corrigido, foco visível, listas preguiçosas, gráficos com eixo
  e descrição falada, motion contido e movimento reduzido.

### Removido
- Gerador de exportação legado e alias de modelo (migrados).

## [1.2.0] — 2026-12-23

### Adicionado
- Motor inteligente: calibração por histórico, diagnóstico de
  cartões-problema/ilusão de fluência, fila com tetos e intercalação,
  previsão de carga 14/30 dias, sessão adaptativa, estatísticas profundas,
  planejamento até data-alvo, conquistas ampliadas (33 marcos).
- Baralho inicial ampliado: 40 → 88 cartões (8 temas × 11), com etiquetas.
- Editor de cartões completo, busca viva, notas editáveis, importação JSON,
  exportação completa (cartões + notas + Virada + plano), Virada persistida.
- Estatísticas visuais com gráficos Canvas próprios, gestos, atalhos de
  teclado e acessibilidade ampliada.
- Room v3 com migração explícita 2→3 (notas, Virada, etiquetas, favorito,
  suspenso), esquema versionado, sem fallback destrutivo.

## [1.1.0] — 2026-12-23

### Adicionado
- Arquitetura em camadas (domain/data/ui/di) com domínio puro e testável.
- Persistência Room com esquema versionado e migração do progresso
  legado (SharedPreferences) sem perda.
- ViewModel + StateFlow, navegação por estado com rota restaurável.
- Exportação livre dos dados em JSON versionado e CSV, com botões na
  tela de Progresso via seletor de arquivos do sistema (SAF).
- Planejamento de estudo: meta diária, dias da semana, agenda de 7 dias.
- Catálogo de versões, lint configurado, CI (testes, lint, builds),
  Dependabot, testes de motor/repositório/ViewModel/exportação/DAO.
- Ícone do aplicativo (adaptativo, desenho original), wrapper do
  Gradle 8.7 versionado, folha de telas e relatório de validação
  (`docs/folha-telas.png`, `docs/VALIDACAO.md`): compilação real
  0 erros/0 warnings, 55 testes verdes, APK assinado sem permissões.

### Alterado
- Posicionamento universal: aplicativo para qualquer estudante;
  veterinária é um tema-exemplo entre outros.
- Guia do aplicativo: dupla original nova — Luz, a pata branca, e
  Lua, a coelha preta (nomes provisórios, aguardando aprovação); Raposa
  apenas como assinatura da marca.
- Release com R8 e remoção de recursos; versão 1.1.0 (versionCode 2).

### Removido
- Nada removido: `ProgressoStore` permanece como legado marcado para
  remoção quando nenhuma tela o citar.

## [1.0.0] — 2026-12-23

### Adicionado
- Primeira versão: quatro telas (Início, Cartões, Progresso,
  Constelações), repetição espaçada, progresso local, DS Humano v2.

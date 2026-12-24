# Contribuindo — VetBrainX Estudos

Obrigado por cuidar deste produto. Poucas regras, todas sérias.

## Antes de codar

1. Leia o [README](README.md) e [docs/ARQUITETURA.md](docs/ARQUITETURA.md).
   Decisão estrutural nova vira ADR no mesmo commit.
2. Posicionamento: aplicativo para **qualquer estudante**, linguagem
   sóbria, premium e universal. Veterinária é um tema-exemplo.
3. Identidade: DS Humano v2 (papel sépia, argila, névoa, nanquim,
   aquarela quente). Sem neon, gradiente frio, vidro ou emoji em peça.
   Guia do aplicativo: Luz, a pata branca, e Lua, a coelha preta (nomes
   provisórios); a Raposa
   é só assinatura discreta da marca.
4. Posse vitalícia é requisito: nada de conta, nuvem, anúncio ou
   rastreamento sem decisão registrada. Dados de quem estuda não se
   apagam por upgrade — migração destrutiva é proibida.

## Fluxo

```bash
# Wrapper versionado (Gradle 8.7): não gere outro por cima.
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 scripts/preflight-qualidade.py  # portão rápido, sem Gradle
```

- Branch curta, commit com mensagem no imperativo e o porquê no corpo.
- PR pelo template: o que muda, como foi verificado, impacto nos dados.
- CI verde é condição de merge (testes, lint, builds).

## Código

- Kotlin oficial, `.editorconfig` da casa, nomes de domínio em pt-BR
  (`responder`, `filaDeRevisao`) e de plataforma em inglês quando é o
  termo consagrado (`ViewModel`, `StateFlow`).
- Domínio não importa Android. Interface não conhece o banco.
  Dependência nova entra pelo catálogo (`gradle/libs.versions.toml`)
  com justificativa no PR; Kotlin/KSP/Compose sobem juntos.
- Erro que pode acontecer vira `Resultado`/`ErroEstudo` com mensagem
  para a pessoa — nunca exceção crua na tela, nunca falha silenciosa.
- Regra nova nasce com teste. Relógio entra por parâmetro/injeção,
  nunca lido dentro da regra.
- Mudou esquema do Room: versão nova + `Migration` + teste de migração
  + esquema em `app/schemas/` commitado.
- Mudou formato de exportação: suba `VERSAO_FORMATO` e documente.
- Cartão novo do baralho inicial: id seguinte, nunca reuso nem edição
  de conteúdo já semeado (append-only); pergunta direta, resposta,
  explicação do porquê, dificuldade e 3 tags. O portão editorial é
  `BaralhoPadraoTest` — se ele reprovar, corrija o cartão.

## Revisão

Quem revisa confere, nesta ordem: dados de quem estuda estão seguros?
A regra está no domínio e testada? A tela continua com uma decisão
principal e acessível? O changelog foi atualizado?

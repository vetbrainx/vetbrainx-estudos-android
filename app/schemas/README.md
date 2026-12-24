# Esquemas do Room

O KSP gera aqui o esquema JSON de cada versão do banco
(`com.vetbrainx.estudos.data.local.VetBrainXDatabase/1.json` etc.)
na primeira compilação. **Commite os arquivos gerados**: eles são a
base para escrever e testar migrações. Não edite à mão.

Estado em 2026-12-23 (banco v4):

- `4.json` — gerado pelo KSP na validação da frente de dados
  (tabela `revisoes` + `notas.tags`); oficial, não editar.

- `2.json` — gerado pelo KSP, oficial.
- `3.json` — escrito à mão espelhando as entidades v3 (a compilação
  de validação roda depois); o KSP regenera o arquivo, inclusive o
  `identityHash` oficial, na primeira compilação com o banco v3.
  Confira o diff: só o hash deve mudar.
- `1.json` — reconstruído a partir da MIGRATION_1_2 (o arquivo nunca
  tinha sido commitado e o teste de migração 1→2 depende dele).
  `identityHash` também é provisório; a validação de migração compara
  tabelas/colunas/índices, não o hash.

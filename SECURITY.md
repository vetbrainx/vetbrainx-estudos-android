# Segurança — VetBrainX Estudos

O aplicativo foi desenhado para não ter superfície de rede: sem conta,
sem nuvem, sem anúncio, sem rastreamento e **zero permissões** no
manifesto. Os dados de quem estuda ficam no aparelho (Room local) e só
saem por exportação livre, iniciada pela própria pessoa.

## O que tratamos como problema de segurança

- Qualquer caminho que faça dado de estudo sair do aparelho sem ação
  explícita de quem estuda.
- Importação de arquivo (JSON) capaz de travar o aplicativo, apagar
  progresso ou gravar conteúdo fora dos limites validados.
- Migração de banco que perca ou exponha progresso.
- Dependência com vulnerabilidade conhecida que afete o aplicativo.

## Como relatar

Não abra issue pública com detalhe explorável nem com dados pessoais.
Use o recurso **"Report a vulnerability"** (Security advisories) do
repositório no GitHub, descrevendo versão do aplicativo, passos para
reproduzir e impacto observado. Se esse recurso não estiver visível,
abra uma issue pedindo um canal privado, sem incluir o detalhe.

## Compromissos

- Confirmar o recebimento e dizer, com honestidade, se é defeito nosso.
- Corrigir sem apagar dados de quem estuda (migração destrutiva é
  proibida neste projeto).
- Registrar a correção no `CHANGELOG.md` quando ela for publicada.

## Fora de escopo

- Aparelho com acesso físico desbloqueado ou sistema modificado: o
  aplicativo não promete proteger dados de quem já controla o aparelho.
- Arquivos exportados pela própria pessoa: depois da exportação, a
  guarda do arquivo é de quem exportou — é o sentido da posse vitalícia.

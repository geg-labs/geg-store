# Pedidos para o geg-design (a partir da GEG Store)

Levantados na readequação de dez/2026. A loja é **Estrito**: estes pontos foram contornados no app e precisam
entrar no guia (geg-labs/geg-design) para valer para todos. Nada foi alterado no repositório do guia.

## Componentes a melhorar no guia
1. **Botão de ação (legado)**: a especificação dá 132 × 36 e não fala de alvo de toque. A loja passou a desenhar a
   pílula de 36 dentro de 48. Registrar "pílula 36, alvo 48" (e o `geg_alvo_toque` = 44 do `dimens.xml` contradiz o
   "Toque mínimo: 48" de `docs/legado/tokens.md`; escolher um).
2. **Estado "Atualizado"**: o legado manda pílula tonal desativada. A loja usa ✓ + texto `texto-2` sem fundo.
   Proposta: variante **Status** (ou `Etiqueta` sem fundo) para estados que não são ação.
3. **Ênfase de Baixar × Atualizar**: o legado põe as duas em `primaria`. Proposta: Atualizar primária, Baixar tonal.
4. **Toque/foco no Android**: o guia define `foco` e `primaria-hover/pressionada`, mas não diz como fica a ondulação
   (RippleDrawable). A loja usa a cor do conteúdo a 16%. Documentar.

## Componentes novos (reutilizáveis)
1. **Ícone reserva com inicial**: o guia prevê o reserva com glifo; com vários apps sem ícone, todos ficam iguais. A
   loja usa a inicial sobre o gradiente da casa. Proposta: `IconeApp` com `inicial` (web, native e especificação Android).
2. **Faixa de ação em lote** ("N atualizações disponíveis · Atualizar tudo", 68 dp, `primaria-suave`): serve a
   qualquer lista com fila de tarefas.

## Fica na loja
Cartão de app expansível (detalhes de dev, notas, chips), bloco *Último erro*, catálogo de erros, puxar para
atualizar com as ondas, fila do Atualizar tudo.

## Limitações e inconsistências encontradas
1. **Saída Android incompleta**: `geg-ds android` gera cores e 14 medidas, mas não a escala tipográfica (item 15,
   seção 13, título grande 28, botão 14), pesos, raios de menu (16) e diálogo (28), tamanho do ícone de app (52/14) nem
   a escala de espaços. A loja usa números fixos no código por isso.
2. **Nomes**: o `colors.xml` gerado usa prefixo `geg_`; a loja usa os nomes sem prefixo e não tem todos os papéis
   (faltavam `primaria_sutil`, `primaria_texto`, `foco`, `sobre_erro_suave`, `icone_*`…). Decidir o formato e a loja migra.
3. **Tipografia divergente**: legado (nome 16, meta 13, título 24) × core (item 15, meta 12,5, título 21).
4. **Glifo da GEG Store**: o preset usa `flask`; `docs/legado/icones.md` e o `docs/DESIGN.md` da loja dizem carrinho.
5. **Contraste do cabeçalho claro**: branco sobre `cabecalho-inicio` dá 2,13:1 (já registrado em `fundamentos/cor.md`).
   O dono gosta do cabeçalho como está; a decisão segue em aberto no guia (opções A–E em `labs/`).
6. **Preset GEG Store × pedido de menos sombra**: o preset é `superficie: elevada`. Se outros apps seguirem a direção
   de menos peso, considerar `plana` com borda sutil no claro.

---

## Prompt para o agente do geg-design

```
Contexto: a GEG Store (geg-labs/geg-store, Kotlin, nível Estrito) passou por uma readequação ao guia e registrou
pendências em docs/PEDIDOS-GEG-DESIGN.md daquele repositório. Implemente no geg-design, seguindo o CLAUDE.md daqui
(core é a fonte única; web e native só desenham; pnpm gerar; pnpm verificar; changeset para mudança visível).

1. geg-ds android: exportar também a escala tipográfica (tamanhos e pesos de corpo, item, meta, seção, título,
   título grande, botão), a escala de espaços, raio de menu, raio de diálogo e o tamanho/raio do ícone de app.
   Teste que confere o dimens.xml gerado.
2. Alvo de toque: decidir 44 ou 48 (hoje dimens.xml diz 44 e docs/legado/tokens.md diz 48) e alinhar docs e gerados.
   Registrar no legado: pílula de ação com 36 desenhados dentro do alvo.
3. Botão de ação (docs/legado/componentes.md): Atualizar = primária, Baixar = tonal; "Atualizado" vira status sem
   fundo (✓ + texto-2). Avaliar uma variante de Etiqueta/Status sem fundo no catálogo (web + native + teste + playground).
4. IconeApp: prop `inicial` para o reserva (gradiente da casa + faixas + inicial em sobre-cabecalho), web e native,
   com teste e exemplo; documentar no legado de ícones.
5. Documentar a ondulação de toque/foco no Android: cor do conteúdo a 16%.
6. Resolver a inconsistência do glifo da GEG Store (preset flask × docs carrinho) com o dono.
7. Registrar a "faixa de ação em lote" como candidata a componente (não implementar ainda).
Não altere a GEG Store. Abra as mudanças numa branch e descreva no changeset.
```

# Como deixar o APK de outro repositório baixável na GEG Store

Vale para **todo repositório de app Android** que a loja vai listar. Resumo: o repo publica cada build
como **GitHub Release com um `.apk` anexado**, e a loja passa a conhecer o repo por um dos caminhos de
[Colocar na loja](#colocar-na-loja). Não precisa de manifesto, *topic* do GitHub nem nome especial de arquivo.

## Passo a passo
1. Crie uma chave de assinatura para o app e salve nos Secrets do repo (ver [Chave](#chave-de-assinatura)).
2. Ajuste o `build.gradle.kts` (abaixo) para `versionName` = tag da release.
3. Copie o [workflow padrão](#workflow-padrão-githubworkflowsbuildyml) e faça um push na `main`.
4. Confira na aba **Releases** do repo que saiu uma release com o `.apk` em *Assets*.
5. Coloque o repo na loja ([Colocar na loja](#colocar-na-loja)) e toque em **Baixar**.

## Obrigatório
1. Cada build publicado vira uma **GitHub Release** com um arquivo `*.apk` em *Assets* (um *Artifact* do Actions não conta).
2. **Tag da release = `versionName` do app** (ex.: `build-12`; um `v` na frente é ignorado).
3. **Sempre a mesma chave de assinatura** (nunca o keystore de debug do CI, que muda a cada execução). Cada app pode ter sua chave, mas ela nunca pode mudar depois do primeiro APK instalado.
4. O workflow precisa de `permissions: contents: write`.

## Como a loja lê as releases
- Consulta as **10 releases mais recentes** do repo e usa a primeira **não-draft** que tem um asset terminado em `.apk`
  (pré-releases contam). Se houver mais de um `.apk`, vale o primeiro; o nome do arquivo é livre.
- **Atualizar** aparece quando a tag dessa release difere do `versionName` instalado. Se a tag não segue o
  `versionName`, a loja ainda funciona com o que ela mesma instalou, mas não reconhece instalações feitas por fora.
- Um APK com `versionCode` menor que o instalado é recusado ("Versão mais antiga"), e um assinado com outra
  chave também ("Assinatura diferente · desinstale antes").

## Recomendado
- `icon.png` (~192×192) na raiz do repo: a loja usa como ícone antes de o app ser instalado.
- `CLAUDE.md` na raiz com stack, como buildar e decisões importantes.

## `build.gradle.kts` do módulo do app
```kotlin
val buildNumber = (findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1
android {
    defaultConfig {
        versionCode = buildNumber
        versionName = "build-$buildNumber"
    }
    signingConfigs {
        create("fixed") {
            storeFile = System.getenv("KEYSTORE_FILE")?.let { file(it) }
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("fixed") } }
}
```

## Chave de assinatura
```bash
keytool -genkeypair -keystore app.jks -alias app -keyalg RSA -keysize 2048 -validity 36500 -storepass SENHA -keypass SENHA -dname "CN=GEG"
```
```bash
gh secret set KEYSTORE_B64 < <(base64 -w0 app.jks)
```
```bash
gh secret set KEYSTORE_PASSWORD -b SENHA
```
```bash
gh secret set KEY_ALIAS -b app
```
Guarde o `app.jks` fora do repo (nunca commite). Perder a chave = não dá mais para atualizar por cima.

## Workflow padrão (`.github/workflows/build.yml`)
Secrets necessários no repo: `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`.
```yaml
name: Build & Release
on:
  push:
    branches: [main]
    paths-ignore: ['**.md', 'docs/**']
  workflow_dispatch:
permissions:
  contents: write
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 17 }
      - uses: gradle/actions/setup-gradle@v4
        with: { gradle-version: "8.9" }
      - name: Restaurar keystore
        env: { KEYSTORE_B64: "${{ secrets.KEYSTORE_B64 }}" }
        run: |
          test -n "$KEYSTORE_B64" || { echo "::error::KEYSTORE_B64 ausente"; exit 1; }
          echo "$KEYSTORE_B64" | base64 -d > "$RUNNER_TEMP/app.jks"
      - name: Build
        env:
          KEYSTORE_FILE: ${{ runner.temp }}/app.jks
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
        run: gradle :app:assembleRelease -PbuildNumber=${{ github.run_number }}
      - name: Publicar release
        env: { GH_TOKEN: "${{ github.token }}" }
        run: |
          cp app/build/outputs/apk/release/*.apk app.apk
          gh release create "build-${{ github.run_number }}" app.apk \
            --title "build-${{ github.run_number }}" --notes "Build automático"
```
Ajuste `:app` e o caminho do APK se o projeto for diferente. Projetos com Gradle wrapper podem trocar `gradle` por `./gradlew`.

## Colocar na loja
A loja não procura repos sozinha por *topic*; ela lista:

- **Escolher apps** (menu ⋮, no celular): mostra os repos dos donos `geg-labs` e `gabrielescorelguerra`
  (constante `OWNERS` em `MainActivity.kt`). Ligue o interruptor do repo. Para um repo de **outro dono**,
  use o rodapé *Adicionar repositório por endereço* (`dono/repo` ou a URL do GitHub). Essa escolha fica só naquele celular.
- **`apps.json`** na `main` da GEG Store (vale para todo celular, sem recompilar):
  ```json
  { "name": "Meu App", "repo": "dono/meu-app", "package": "com.exemplo.meuapp", "icon": "https://…/icone.png" }
  ```
  `package` e `icon` são opcionais: sem `package` a loja descobre o pacote no primeiro download (e só então
  consegue avisar atualizações em segundo plano); sem `icon` ela tenta `icon.png` na raiz do repo.

**Público ou privado:** repo público funciona sem nada; privado exige o token do GitHub em *Menu ⋮ → Ajustes → GitHub*
(com acesso de leitura ao repo). O dono pode ser a conta pessoal ou a organização `geg-labs`.

## Deu errado?
| Na loja | Causa provável |
|---|---|
| "sem release com APK" | o `.apk` foi como *Artifact* do Actions, não anexado à release; ou a release é draft |
| Sempre **Atualizar** depois de instalar | tag ≠ `versionName` |
| "Assinatura diferente · desinstale antes" | chave mudou (ou o app instalado veio de um build de debug) |
| "Limite do GitHub atingido" | sem token, a API permite 60 consultas/h; configure o token em Ajustes |

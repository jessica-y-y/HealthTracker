# HealthTracker para Android (Kotlin)

Diário de bem-estar para adultos: alimentação, água e sono. Os dados ficam cifrados no aparelho e só saem dele por decisão da pessoa. O aplicativo não faz diagnóstico.

## Módulos

- `nucleo`: regras em Kotlin puro, sem Android (avisos, referências, hash, cifra do backup, busca de alimentos, clientes de rede).
- `app`: interface em Jetpack Compose, banco Room cifrado com SQLCipher, Android Keystore, Health Connect, leitor de código de barras e geração de PDF e CSV.

## Como compilar

Requisitos: Java 21 e Android SDK (Software Development Kit) com a plataforma 37.

- Testes das regras e das telas: `./gradlew :nucleo:test :app:testDebugUnitTest`
- APK de teste: `./gradlew :app:assembleDebug`
- Testes em aparelho ou emulador: `./gradlew :app:connectedDebugAndroidTest`

O workflow "Android nativo" do GitHub Actions executa todos e publica o APK como artefato.

## Como os dados são protegidos

- Banco: SQLCipher com chave aleatória de 256 bits. Essa chave fica cifrada por outra, guardada no Android Keystore e liberada por biometria ou senha do aparelho.
- Backup: AES-256-GCM, com chave derivada da senha por PBKDF2-HMAC-SHA256 (600 mil iterações). A senha não é guardada. O arquivo é cifrado antes de sair do aparelho.
- Google Drive: permissão `drive.file`, que dá acesso somente ao arquivo criado pelo aplicativo.
- Integridade: cada registro tem um hash SHA-256 com sal aleatório próprio, no formato `bytes32`.

### Formato do arquivo de backup (versão 1)

| Bytes | Conteúdo |
| --- | --- |
| 4 | `HTBK` |
| 1 | versão |
| 4 | iterações do PBKDF2 |
| 16 | sal |
| 12 | nonce |
| restante | JSON compactado (gzip) e cifrado, com etiqueta de autenticação |

## Como os avisos funcionam

- Média dos 7 dias completos anteriores, com pelo menos 5 dias de registro suficiente.
- Dia suficiente: duas refeições diferentes (alimentação), dois registros (água) ou duas horas (sono).
- Nutriente só é apontado como baixo se ao menos 80% dos alimentos do período tiverem esse dado.
- O mesmo aviso não se repete em menos de 7 dias.
- Quem informa gestação, amamentação ou situação de risco não recebe avisos.

## Fontes

- Composição de alimentos: Tabela Brasileira de Composição de Alimentos (TACO), 4ª edição, NEPA/Unicamp, 2011. O arquivo `taco.json` é gerado por `ferramentas/gerar_base_taco.py` a partir da planilha oficial.
- Produtos embalados: Open Food Facts, sob a licença ODbL (Open Database License).
- Proteína, fibra, cálcio e ferro: Dietary Reference Intakes, Institute of Medicine (EUA), 2001, 2005 e 2011.
- Sódio: Organização Mundial da Saúde (OMS), 2012.
- Água: European Food Safety Authority (EFSA), 2010.
- Sono: National Sleep Foundation (EUA), 2015.

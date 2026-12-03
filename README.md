# MQTT Senai

Cliente Android para um broker MQTT (CloudAMQP / LavinMQ). Assina canais, mostra as mensagens que chegam do Node-RED e guarda configurações no próprio broker. Escrito em Kotlin com Jetpack Compose, Hilt e o cliente HiveMQ.

## Funcionalidades

- **Conexão** por TLS (porta 8883) com servidor, vhost, usuário e senha. A senha fica criptografada com uma chave do Android Keystore.
- **Canais**: assinar e remover tópicos, com curingas (`senai/#`). A lista é salva e restaurada ao reconectar.
- **Sensores**: um card por `sensor` com o último valor, a hora (`ts`), um gráfico de linha das últimas 100 leituras e mín/máx. Mensagens que não são o JSON esperado não entram aqui.
- **Mensagens**: as últimas 1000, da mais nova para a mais antiga, gravadas no aparelho (Room): sobrevivem a "Sair" e a fechar o app. Desinstalar apaga o histórico. Um JSON no formato abaixo aparece como `sensor X: valor`; qualquer outro texto aparece cru.
- **Configurações**: pares chave/valor guardados no broker como mensagens *retained* em `config/<chave>`. Quem conecta recebe todas ao assinar.
- **Mensagens offline**: o app usa sessão MQTT persistente. Enquanto ele está fechado ou desconectado, o broker guarda as mensagens dos canais assinados (QoS 1) e as entrega ao reconectar.
- **Segundo plano**: um serviço em primeiro plano mantém a conexão aberta e notifica cada mensagem nova quando o app não está visível.
- **Conexão automática**: ao abrir o app ele reconecta sozinho, a menos que você tenha tocado em "Sair". Se falhar, cai na tela de conexão com os campos preenchidos; quando a causa é falta de rede, ele continua tentando sozinho (a cada 5 s, dobrando até 1 min).
- **Estado da conexão**: a barra do topo mostra um ponto verde com "Conectado" (ou âmbar com "Reconectando…") e a hora da última mensagem recebida desde que o app abriu.
- **Alertas por sensor**: no card do sensor, "Definir alerta" cria uma regra "acima de" ou "abaixo de" um limite (uma por sensor). Sensor com regra só gera notificação quando a regra dispara, e o valor fica vermelho no card; sensor sem regra continua notificando toda leitura.
- **Atualização**: ao abrir, o app consulta a última Release do GitHub; se for mais nova que a instalada, mostra um aviso com botão para abrir a página e baixar o APK. Sem internet, nada aparece.

## Payload esperado

```json
{"sensor": "temp1", "valor": 23.5, "ts": 1733100000}
```

`sensor` e `valor` são obrigatórios; `ts` é opcional; campos extras são ignorados. Se faltar um campo obrigatório ou o texto não for JSON, a mensagem é mostrada como "payload não reconhecido".

## Requisitos

- JDK 17 ou mais novo (o do Android Studio serve)
- Android SDK com a plataforma 37.1
- Celular ou emulador com Android 8.0 (API 26) ou superior
- Uma instância MQTT. Testado com o plano gratuito *Loyal Lemming* do CloudAMQP (LavinMQ).

## Configuração local

Valores da sua máquina ficam em `local.properties`, que **não vai para o git**:

```properties
sdk.dir=C\:\\Users\\voce\\AppData\\Local\\Android\\Sdk

# Opcional: já vêm preenchidos na tela de conexão
mqtt.defaultHost=seu-servidor.lmq.cloudamqp.com
mqtt.defaultVhost=seu-vhost
mqtt.defaultUser=seu-usuario
```

A senha **nunca** vai em arquivo: digite-a na tela de conexão.

No plano compartilhado do CloudAMQP, o usuário MQTT é `vhost:usuário`. O app monta isso sozinho a partir dos campos Vhost e Usuário.

## Build e execução

```powershell
# Instala como "MQTT Senai (debug)" (br.senai.mqtt.debug)
.\gradlew installDebug

# Só gera o APK, em app\build\outputs\apk\debug\app-debug.apk
.\gradlew assembleDebug
```

O release ainda não usa R8, porque as regras do HiveMQ/Netty não foram validadas.

## Testes

```powershell
.\gradlew testDebugUnitTest ktlintCheck
```

Os testes rodam na JVM, sem rede: leitura do payload, repositório de canais e o ViewModel de conexão. Para formatar o código: `.\gradlew ktlintFormat`.

O teste de ponta a ponta é manual: instale o APK, conecte, assine `senai/#`, mande o app para segundo plano e publique um JSON no tópico `senai/sensor` pelo Node-RED ou por qualquer cliente MQTT. A notificação deve aparecer.

## Node-RED

No nó **mqtt out**, configure o broker assim:

| Campo | Valor |
|---|---|
| Servidor | o mesmo host do app, só o host (sem `/vhost` no fim) |
| Porta | `8883`, com **Usar TLS** marcado e "Verifique o certificado do servidor" ligado |
| Protocolo | MQTT 3.1.1 |
| Usuário | `vhost:usuário` (por exemplo `meuvhost:meuusuario`) |
| QoS | 1 |
| Tópico | por exemplo `senai/sensor` |

Use um nó `json` antes do `mqtt out` se o `msg.payload` for um objeto.

## Arquitetura

```
UI (Compose) ──eventos──▶ ViewModel ──▶ Repositório ──▶ MqttGateway (HiveMQ)
      ▲                      │                │
      └── StateFlow<UiState> ┘                └── DataStore (config local, senha criptografada)

MqttService (foreground) ──▶ ChannelRepository.incoming ──▶ notificações
```

```
app/src/main/java/br/senai/mqtt/
├── data/
│   ├── mqtt/     MqttGateway (interface) e HiveMqttGateway; parser do payload
│   ├── local/    DataStore: conexão e canais; SecretCipher (Keystore)
│   ├── session/  SessionRepository: conectar e sair
│   └── channel/  ChannelRepository: canais, mensagens e configurações
├── di/           módulos Hilt
├── service/      MqttService (conexão viva em segundo plano + notificações)
└── ui/           connect, main, theme
```

- O estado da sessão (`Loading`, `Disconnected`, `Connected`) decide a tela. Conectar ou sair troca de tela sozinho.
- Os testes usam uma implementação falsa de `MqttGateway`, sem rede.
- Versões das dependências ficam em `gradle/libs.versions.toml`.

## Limitações conhecidas

- **Fila no broker tem limite.** No plano gratuito do CloudAMQP o máximo é de 20 000 mensagens guardadas. Passando disso, o broker descarta ou recusa mensagens (comportamento não verificado).
- **"Sair" não apaga a fila.** O broker continua guardando as mensagens do app desconectado. Para parar, remova os canais antes de sair, ou apague a fila `mqtt.<id do app>` no painel do LavinMQ.
- **Reinstalar deixa uma fila órfã.** Cada instalação gera um identificador próprio (`android-<uuid>`). Ao desinstalar ou limpar os dados, a fila antiga continua no broker, sem ninguém para consumi-la, e deve ser apagada à mão.
- **Mensagens com QoS 0 não são guardadas.** Só as publicadas com QoS 1 ou 2 sobrevivem ao app offline; configure o `mqtt out` do Node-RED com QoS 1.
- **Sem reconexão após o sistema matar o serviço.** O serviço não reinicia sozinho nem ao ligar o aparelho; é preciso abrir o app e conectar de novo. Alguns fabricantes (Samsung, Xiaomi) encerram serviços para economizar bateria; nesse caso, desative a otimização de bateria para o app.
- **Notificação por tópico.** Uma mensagem nova substitui a anterior do mesmo tópico.
- **Sem R8 no release.**
- Testado em emulador (Android 17, API 37). Em aparelho físico, só conexão e recebimento de mensagens; consumo de bateria e alertas com a tela apagada ainda não foram verificados.
- Envio pelo Node-RED até o app: testado e funcionando.

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| "Usuário ou senha incorretos." | Senha errada, ou vhost/usuário trocados. O usuário MQTT é `vhost:usuário`. |
| "Não foi possível conectar." | Sem internet, host errado, ou o plano não expõe MQTT na porta 8883. |
| Conecta, mas não recebe nada | Canal não assinado, ou o Node-RED publica em outro tópico, em outro vhost ou sem TLS. |
| Notificação não aparece | Permissão de notificação negada (Android 13+), ou o app está visível na tela. |
| Emulador muito lento | A conexão pode levar dezenas de segundos; use aparelho físico ou um emulador com aceleração. |

## Configurações no broker

`config/<chave>` é uma convenção do app, não um recurso do MQTT. Para apagar uma configuração, o app publica um payload vazio com *retain* no mesmo tópico, e é isso que o botão "Remover" faz.

## Dados de teste

Sem o Node-RED, `scripts/publicar-teste.ps1` publica leituras aleatórias de `temp1` e `umid1` em `senai/teste/a`
(servidor, vhost e usuário vêm do `local.properties`; a senha vem de `MQTT_SENHA` ou é pedida na hora):

```powershell
.\scripts\publicar-teste.ps1 -Quantidade 20
```

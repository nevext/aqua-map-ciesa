# Como o AquaMap funciona por dentro

Guia para entender o projeto do zero: como ele nasceu, quais ferramentas usa e o que cada arquivo faz. Serve para estudar e para a defesa.

---

## 1. Como o projeto chegou até aqui (história do Git)

Dá para ver tudo com `git log`. Em ordem:

| Quando | O que foi feito | Por quê |
|---|---|---|
| 23 e 24/10 | `Initial commit` e `first commit` | Repositório criado, com README vazio. |
| 24/10, 11h10 | **"adicionado as dependências via pom.xml"**: nasce o `pom.xml`, com um `App.java` de 5 linhas (um "olá mundo") | Primeiro passo: configurar o **Maven** e a biblioteca **Apache POI**, antes de escrever o sistema. |
| 24/10, 12h49 | **"adicionado classes e methods"**: `Sensor`, `Medicao`, `SensorApp`, `SistemaApp`, `SistemaAquaMap`, `RegistroColeta`, `ExportadorXlsx` | O núcleo: sensor simulado, recebimento da coleta, cálculo do índice, gravação em CSV e XLSX. |
| 28/10 | **"finalização do codigo e criação do doc"**: `RegrasQualidade`, `PainelServidor`, `painel.html`, `comunidades.csv`, README, relatório | O painel web (mapa, gráficos, alertas) e a documentação da Etapa 1. |
| 12/11 | Scripts `.cmd`, novo painel com menu lateral e depois todo o redesenho: aba **Sensor** dentro do painel, "começar do zero" com backup, aviso de planilha criada, filtros por bairro e responsável, `iniciar.cmd` e `reiniciar.cmd` | Deixar a demonstração simples, visual e sem precisar de terminal para o sensor. |

Um laboratório de álgebra linear chegou a existir no painel, mas foi **removido**: a explicação matemática ficou nos slides (`doc/SLIDE5_ALGEBRA_LINEAR.md`).

---

## 2. As ferramentas, uma a uma

**Java 21.** A linguagem de todo o sistema (`src/main/java`).

**Maven e o `pom.xml`.** Maven é a ferramenta que compila o projeto e baixa as bibliotecas. O `pom.xml` diz três coisas:
- a dependência **Apache POI** (`poi-ooxml`, versão 6.0.0), que baixa sozinha na primeira vez;
- o plugin do compilador, com Java 21;
- o plugin **exec**, que define três "atalhos": `sistema`, `sensor` e `reiniciar`. É por isso que `mvn compile exec:java@sistema` liga o sistema. Cada atalho aponta para uma classe com `main` (`SistemaApp`, `SensorApp` e `ReiniciarApp`).

**Apache POI.** Biblioteca do Java para criar e ler arquivos do Office. O projeto usa só para **gerar o `.xlsx`** (`ExportadorXlsx`).

**`HttpServer` do próprio Java.** O painel é servido por esse servidor web que já vem no JDK (`com.sun.net.httpserver`), então não precisou de nenhum framework.

**Leaflet e Chart.js.** Bibliotecas JavaScript, carregadas da internet (CDN) dentro do `painel.html`: Leaflet desenha o mapa e Chart.js desenha os gráficos. Por isso o painel precisa de internet.

---

## 3. A arquitetura em um desenho

```
Navegador (painel.html)  ──HTTP, porta 8080──►  PainelServidor  ──►  SistemaAquaMap  ──►  data/<responsável>/coletas.csv e .xlsx
   lê:      GET  /api/dados                                              ▲
   escreve: POST /api/coleta, /api/agendar, /api/reiniciar               │
                                                                         │
SensorApp (terminal, opcional)  ──socket, porta 5050──►  SistemaApp ─────┘
```

- **Um único programa** (`SistemaApp`) fica ligado e faz tudo: guarda os dados, calcula e serve o painel.
- O **painel** conversa com ele por HTTP. Pode **ler** (`/api/dados`) e **escrever** (aba Sensor).
- O **`SensorApp`** (terminal) é a forma antiga de enviar coletas, por **socket**. Continua funcionando.
- O "banco de dados" são **arquivos**: CSV e XLSX por responsável. Quando o sistema liga, ele relê os CSV.

---

## 4. O caminho de uma coleta, passo a passo

Quando você clica em **Coletar agora** na aba Sensor:

1. **`painel.html`** manda `POST /api/coleta` com responsável, bairro e modo (`normal` ou `proximo_mes`).
2. **`PainelServidor.receberColetaDoPainel`** confere se o pedido é válido (veja a seção 6), limpa os textos e pede 3 medições aos sensores.
3. **`Sensor.coletar`** parte da coleta anterior (ou do valor típico: pH 7,2, turbidez 3, temperatura 25), soma uma variação pequena (`nextGaussian`) e, na turbidez, às vezes uma chuva forte (10%). Respeita os limites (pH 6–9, turbidez 0,5–50, temperatura 20–35) e devolve uma **`Medicao`** (indicador, valor, unidade, hora).
4. **`SistemaAquaMap.receberColeta`** faz o trabalho de verdade:
   - confere se há agendamento bloqueando a coleta;
   - separa pH, turbidez e temperatura das medições;
   - transforma cada valor em **nota de 0 a 10** (`pontuarPH`, `pontuarTurbidez`, `pontuarTemperatura`);
   - calcula o **índice** como produto escalar das notas com os pesos (⅓, ⅓, ⅓) (`produtoEscalar`);
   - classifica: BOA ≥ 8, REGULAR ≥ 5, senão RUIM, e o pior indicador limita o resultado (`RegrasQualidade.classificar`): fora da faixa, no máximo REGULAR; nota abaixo de 5 (turbidez acima de 25 NTU), RUIM;
   - compara com a coleta anterior do mesmo responsável e bairro (`analisarVariacao`);
   - cria um **`RegistroColeta`**, guarda na lista em memória e chama `salvarColeta`.
5. **`salvarColeta`** regrava `data/<responsável>/coletas.csv` e chama o **`ExportadorXlsx`** para refazer o `.xlsx`. Depois escreve no terminal "Planilha criada/atualizada".
6. O servidor responde com um JSON (índice, classificação, valores, se a planilha foi criada).
7. O painel mostra o resultado e o aviso. Em seguida, a cada 5 segundos, ele pede `GET /api/dados` e redesenha mapa, gráficos e alertas **se algo mudou**.

---

## 5. Arquivo por arquivo

### Núcleo (regras e dados)

| Arquivo | O que faz | O que olhar |
|---|---|---|
| `Medicao.java` | Uma medição: indicador, valor, unidade e hora. | `paraMensagem` / `deMensagem` transformam em texto `indicador;valor;unidade` (formato do socket). |
| `Sensor.java` | Sensor simulado. | `coletar(anterior)`: `típico + 0,3 × (anterior − típico) + gaussiana × desvio`, mais o evento de chuva na turbidez. `ph()`, `turbidez()` e `temperatura()` criam os três sensores. |
| `RegistroColeta.java` | Uma coleta completa e salva (os 11 campos do CSV). | `paraCSV` / `deCSV`. O `deCSV` aceita também formatos antigos (8 e 10 campos), para não perder histórico. |
| `RegrasQualidade.java` | Limites (pH 6,5–8,5; turbidez 5 NTU; temperatura 30 °C) e a recomendação de cada problema. | `classificar` dá BOA/REGULAR/RUIM; `problemas(coleta)` lista o que está fora; `recomendacao(problema)` dá o "o que fazer". |
| `SistemaAquaMap.java` | **O coração do sistema.** Guarda o histórico em memória, calcula, compara e grava. | `receberColeta`, `pontuar*`, `produtoEscalar`, `analisarVariacao`, `carregarHistorico`, `salvarColeta`, `reiniciarDados`. |
| `ExportadorXlsx.java` | Monta a planilha com Apache POI. | Cria um "livro", uma aba "Coletas", linhas de título, nota, referências, cabeçalho e uma linha por coleta, mais estilos, filtro e linhas congeladas. |

### Programas que ligam tudo

| Arquivo | O que faz |
|---|---|
| `SistemaApp.java` | O `main` principal. Cria o `SistemaAquaMap`, liga o `PainelServidor` (porta 8080) e abre o `ServerSocket` (porta 5050), onde fica num laço esperando mensagens do `SensorApp`. |
| `SensorApp.java` | O sensor no terminal: pergunta responsável e bairro, gera as 3 medições, manda pelo socket e mostra a resposta. Enter = coleta normal, `0` = próximo mês, `S` = sair. |
| `PainelServidor.java` | O servidor web. Rotas: a página (`/`), `GET /api/dados` e as três rotas `POST` da aba Sensor. Monta o JSON "na mão", juntando textos (sem biblioteca de JSON). |
| `ReiniciarApp.java` | O `main` do "começar do zero" pelo terminal: só chama `SistemaAquaMap.arquivarDados()`. |

### Interface

| Arquivo | O que faz |
|---|---|
| `src/main/resources/painel.html` | **Um arquivo só** com HTML (estrutura), CSS (visual) e JavaScript (comportamento). O JavaScript faz `fetch('/api/dados')` a cada 5 s, e funções `desenhar...` preenchem cada tela. Usa Leaflet (mapa) e Chart.js (gráficos). |

### Pastas e scripts

| Item | Para que serve |
|---|---|
| `data/comunidades.csv` | Bairros e coordenadas do mapa (`bairro;latitude;longitude`). |
| `data/<responsável>/` | `coletas.csv` e `coletas.xlsx` de cada pessoa. |
| `data/agendamentos.csv` | Próximas coletas agendadas. |
| `data/backup/` | Cópias criadas pelo "começar do zero". O sistema não lê essa pasta. |
| `iniciar.cmd`, `parar.cmd`, `reiniciar.cmd`, `sistema.cmd`, `sensor.cmd` | Atalhos para ligar, desligar, limpar e rodar partes do sistema. |
| `doc/` | Etapa 1, relatório, roteiro dos slides e este guia. |

---

## 6. Detalhes importantes do código

**`synchronized` em `SistemaAquaMap`.** O painel (servidor web) e o socket do sensor rodam em *threads* diferentes e podem mexer na mesma lista ao mesmo tempo. `synchronized` faz um esperar o outro terminar, evitando dados quebrados.

**Segurança das rotas de escrita.** O `PainelServidor.lerRequisicaoDoPainel` só aceita `POST` com o cabeçalho `X-AquaMap: 1`. Só a nossa página manda esse cabeçalho, então outro site aberto no navegador não consegue gravar coletas. Isso **não é login**: quem alcançar a porta 8080 na rede ainda pode usar as rotas.

**Limpeza dos textos.** Responsável e bairro viram texto sem `;` nem quebra de linha (senão quebrariam o CSV, que separa por `;`) e com no máximo 60 caracteres. O nome da pasta também é "limpo" (`nomeSeguro`), para ninguém gravar fora de `data/`.

**Por que o painel só redesenha quando algo muda.** Ele compara o texto do JSON novo com o anterior. Assim o popup do mapa não fecha sozinho a cada 5 segundos.

**Como o histórico sobrevive.** Os dados ficam em memória enquanto o sistema roda, mas cada coleta regrava os CSV. Ao ligar, `carregarHistorico` lê todos os `coletas.csv` de `data/`, **menos** os de `data/backup/`.

**"Começar do zero".** `arquivarDados` **move** (não apaga) os `coletas.csv`, `coletas.xlsx` e `agendamentos.csv` para `data/backup/<data e hora>/` e depois limpa a memória.

---

## 7. Onde está a álgebra linear no código

| Conceito | Onde está |
|---|---|
| Coleta como vetor **x** = (pH, turbidez, temperatura) | Arrays `double[]` em `SistemaAquaMap.receberColeta` e `analisarVariacao` |
| Produto escalar (o índice) | `SistemaAquaMap.produtoEscalar(pontuacoes, pesos)` |
| Vetor diferença (alerta de variação brusca) | `SistemaAquaMap.analisarVariacao`: `variacao[i] = atual[i] − anterior[i]` |
| Matriz do histórico (m × 3) | `matrizHistorico`: **só é preenchida e não entra em nenhum cálculo ainda** |

A matriz `A = diag(2; 0,2; 0,5)` dos slides é a **forma matemática** de escrever as regras de pontuação. No código ela aparece como três funções (`pontuarPH`, `pontuarTurbidez`, `pontuarTemperatura`) com o mesmo resultado. Veja `doc/SLIDE5_ALGEBRA_LINEAR.md`.

---

## 8. Conceitos de Java que aparecem (bom saber explicar)

| Conceito | Onde aparece |
|---|---|
| Classe e objeto | `RegistroColeta`, `Medicao`, `Sensor` (cada coleta é um objeto) |
| `ArrayList` | O histórico em `SistemaAquaMap` |
| Encapsulamento (`private` + `get...`) | `RegistroColeta` |
| Socket (`ServerSocket`, `Socket`) | `SistemaApp` (servidor) e `SensorApp` (cliente) |
| Servidor HTTP e referência de método (`this::enviarDados`) | `PainelServidor.iniciar` |
| `try-with-resources` | Leitura de arquivos e sockets: fecha sozinho no fim |
| `Files` e `Path` | Ler e gravar CSV, mover para o backup |
| Exceções (`try/catch`) | O sistema não cai quando recebe dado inválido |

---

## 9. Como estudar o código na prática

Ordem sugerida de leitura:
1. `Medicao` → `Sensor` → `RegistroColeta` (as peças pequenas).
2. `SistemaAquaMap.receberColeta` (leia só esse método primeiro).
3. `SistemaApp` (como as mensagens chegam).
4. `PainelServidor` (como o painel recebe os dados).
5. Por último, o `painel.html`: comece pelas funções `atualizar` e `desenharSituacao`.

Experimentos simples (rode, mude um número e veja o painel):
- Em `RegrasQualidade`, troque `TURBIDEZ_MAXIMA` e veja os alertas mudarem.
- Em `SistemaAquaMap.pontuarPH`, troque o `2.0` e veja as notas mudarem.
- Em `PainelServidor`, troque `LIMITE_ALERTAS`.

---

## 10. Perguntas que podem aparecer na defesa

**Por que arquivos CSV e não um banco de dados?** Por simplicidade e porque a planilha serve ao mesmo tempo de backup e de relatório para escolas. Um banco de dados fica como trabalho futuro.

**Por que socket e HTTP?** O socket veio primeiro (o `SensorApp` no terminal). O HTTP foi acrescentado para o painel e para o sensor ficar dentro dele. Os dois chamam o mesmo `receberColeta`.

**O que o Maven faz?** Compila, baixa a biblioteca Apache POI e cria os atalhos `exec` para ligar cada programa.

**O sensor é real?** Não. É simulado: varia em torno de valores típicos a partir da coleta anterior, com chuva forte em cerca de 10% das coletas. Para um sensor real, bastaria um programa que mande as medições para a mesma porta ou rota.

**Por que a média pode esconder um problema?** Porque o índice é uma média das três notas: com turbidez de 50 NTU e o resto ideal, ele ainda dá 6,67. Por isso o pior indicador limita a classificação (nesse caso, RUIM), e o painel mostra também as réguas de cada indicador e os alertas separados.

# OrderLab

API experimental de pedidos e notificações para o TCC «Evolução de monólito para microsserviços: critérios quantitativos e qualitativos para extração de serviço».

## Estágio atual

A Variante A implementa a criação de pedidos com uma tentativa síncrona de notificação, as consultas de pedidos e a consulta do estado da notificação. A Variante B, implementada no mesmo código, processa a notificação em segundo plano no mesmo processo, com nova tentativa e recuperação. O ambiente integrado inclui PostgreSQL, simulador HTTP, Prometheus e Grafana. As execuções realizadas até aqui são pilotos de preparação (pilotos da Variante A concluídos entre 11 e 15/12/2026); não constituem a coleta oficial do estudo.

| Variante | Organização | Situação |
| --- | --- | --- |
| A | Monólito com tentativa síncrona | Implementada; piloto de carga concluído |
| B | Processamento assíncrono persistido no mesmo processo | Implementada; piloto de carga pendente |
| C | Processamento assíncrono em serviço separado | Planejada |

A comparação A × B avaliará a assincronia; B × C avaliará a extração com recursos e concorrência controlados. O estudo não pressupõe vantagem de microsserviços. O banco compartilhado planejado para C continuará sendo uma dependência comum.

## Tecnologias e organização

Java 21, Spring Boot 4.1.1, Web MVC, Validation, Data JPA, PostgreSQL 18, Lombok, Actuator, Micrometer Prometheus, Maven, Docker Compose e Buildx/Bake.

O pacote base é `com.viratech`, organizado em `clients`, `controllers`, `dtos`, `enums`, `mappers`, `models`, `repositories` e `services`. A organização atual é em camadas; não há pacotes de módulos de negócio separados.

| Entidade | Responsabilidade |
| --- | --- |
| `Order` | Cliente, valor total, data e itens do pedido |
| `OrderItem` | Descrição, quantidade e preço unitário |
| `NotificationTask` | Destinatário, conteúdo, estado, tentativas, datas e último erro |

Os estados `PENDING`, `PROCESSING`, `COMPLETED` e `FAILED` pertencem à tarefa de notificação, não ao pedido.

## Estratégia de variantes (padrão Strategy)

Durante a criação da Variante A, foi introduzido o modelo de projeto **Strategy**, padrão muito usado quando o projeto tem variantes que compartilham o mesmo objetivo mas exigem **baixo acoplamento e troca de tratamento nas regras de negócio**. Aqui, o que varia entre A, B e C não é *o que* a notificação faz, e sim *como e quando* ela é processada. Essa abordagem permitiu que os testes fossem realizados obedecendo o princípio **Aberto-Fechado (Open/Closed — OCP)** do SOLID: é possível alterar a variante sob teste apenas trocando a configuração `orderlab.variant` no `application.yaml` (no Docker Compose, pela variável `ORDERLAB_VARIANT`), sem modificar o fluxo de criação de pedidos.

### O ponto de troca

A decisão foi isolada em um ponto de extensão único. O `OrderService` deixou de chamar diretamente o serviço concreto de notificação e passou a depender de uma abstração:

```java
// OrderService — não conhece a variante; apenas entrega a tarefa para processamento
notificationDispatcher.dispatch(result.notificationTaskId());
```

```java
// Contrato comum a todas as variantes
public interface NotificationDispatcher {
    void dispatch(Long taskId);
}
```

A implementação concreta em uso é escolhida em tempo de inicialização pela propriedade `orderlab.variant`, por meio de `@ConditionalOnProperty`. Trocar a variante é, portanto, uma mudança de **configuração**, não de código:

| Variante | Implementação do dispatcher | Mecanismo de seleção |
| --- | --- | --- |
| A | `SynchronousNotificationDispatcher` | `@ConditionalOnProperty(..., havingValue = "A", matchIfMissing = true)` |
| B | `BackgroundNotificationDispatcher` e `NotificationWorker` (mesmo processo) | mesma propriedade, `havingValue = "B"` |
| C (planejada) | dispatcher que delega a serviço separado | mesma propriedade, `havingValue = "C"` |

### Variante A — estado atual

A Variante A é **conservadora de comportamento**: `SynchronousNotificationDispatcher.dispatch(taskId)` apenas delega para `NotificationService.process(taskId)`, processando a notificação de forma síncrona no caminho da requisição. Ou seja, o padrão foi introduzido como um *refactoring* que preserva integralmente o comportamento anterior, sem adicionar assincronia, retry ou persistência — essas são responsabilidades das variantes futuras.

### Como B e C se conectam

- **Variante B (implementada):** `BackgroundNotificationDispatcher` não processa nada no caminho da requisição; a tarefa `PENDING` gravada com o pedido é a fila. O `NotificationWorker`, no mesmo processo, reserva as tarefas no banco (`FOR UPDATE SKIP LOCKED`), envia com até `orderlab.worker.concurrency` envios simultâneos e, em caso de falha, agenda nova tentativa (`NotificationRetryPolicy`). O `OrderService` e o fluxo da Variante A permanecem inalterados. Detalhes em [`docs/variante-b.md`](docs/variante-b.md).
- **Variante C:** na ponta da API, o dispatcher passaria apenas a *entregar* a tarefa (publicar em um *broker* ou, no padrão *outbox*, nenhum trabalho — a própria linha `PENDING` já é a fila consumida por um worker separado). O padrão mantém o `OrderService` estável, mas é preciso registrar uma limitação: a extração em microsserviço é, essencialmente, uma **mudança de topologia de implantação** (deployable separado, transporte entre processos, confiabilidade distribuída e observabilidade trans-processo), que o Strategy por si só não resolve — ele apenas deixa o ponto de troca limpo. Além disso, o contrato atual `dispatch(Long taskId)` pressupõe que o worker consiga reidratar a tarefa pelo identificador (banco compartilhado / leitura comum); uma Variante C com banco próprio exigiria enriquecer a mensagem com o payload.

> Em resumo: o Strategy cobre a **seleção da estratégia de despacho na API** para A, B e C; a Variante C traz preocupações adicionais de sistemas distribuídos que serão tratadas na sua implementação, sem reintroduzir acoplamento no fluxo de pedidos.

## Fluxo implementado

1. Validar a entrada e calcular o total no servidor.
2. Gravar pedido, itens e tarefa `PENDING` na mesma transação.
3. Confirmar a transação antes da comunicação externa.
4. Registrar `PROCESSING`, incrementar tentativas e chamar o simulador.
5. Registrar `COMPLETED` ou `FAILED` conforme o resultado observado pelo cliente.
6. Retornar `201 Created` com os dados do pedido quando a criação e o tratamento da tentativa terminarem normalmente, inclusive nas falhas de comunicação tratadas.

A resposta do POST não inclui o estado da tarefa; ele é consultado em `GET /api/v1/orders/{id}/notification`. Não há retry automático na Variante A. Interrupções podem deixar tarefas intermediárias sem recuperação automática. Na Variante B, os passos 4 e 5 ocorrem no worker, depois da resposta: falhas voltam a `PENDING` com nova tentativa agendada (até 5 tentativas) e tarefas interrompidas em `PROCESSING` são recuperadas após 60 s. O cliente usa timeout de conexão de 2000 ms e de leitura de 5000 ms; timeout não cancela necessariamente o processamento remoto.

## Execução integrada com Docker Compose

### 1. Pré-requisitos e pastas

Execute os comandos em Bash no Linux/WSL, com Docker Engine acessível e Compose 2.27.1 ou posterior. A primeira execução precisa de internet para baixar as imagens publicadas; construir novas versões também baixa as dependências Maven. JDK e Maven locais não são necessários para a execução inteiramente em Docker.

```bash
docker version
docker compose version
docker buildx version
```

O Compose fica na raiz do OrderLab e usa imagens publicadas; os blocos `build` estão comentados. Ao reativá-los, `build.context: ../notification-simulator` pressupõe projetos em pastas irmãs. Não é uma exigência do Docker: ajuste o contexto se usar outra organização.

| Arquivo relativo à pasta do OrderLab | Função |
| --- | --- |
| `docker-compose.yaml` | Orquestra os cinco serviços |
| `Dockerfile` | Compila e executa o OrderLab |
| `../notification-simulator/Dockerfile` | Compila e executa o simulador |
| `monitoring/prometheus.yml` | Coleta das métricas |
| `monitoring/grafana/datasources.yml` | Provisiona a fonte Prometheus |

Em cada aplicação, `Dockerfile`, `pom.xml` e `src` devem estar na raiz do contexto correspondente. Os dois YAMLs de monitoramento devem ser arquivos, não diretórios.

### 2. Variáveis locais

Crie ou complete `.env` na pasta do OrderLab com valores literais, por exemplo:

```dotenv
POSTGRES_DB=orderlab
POSTGRES_USER=orderlab
POSTGRES_PASSWORD=defina_uma_senha_local
GRAFANA_ADMIN_PASSWORD=defina_outra_senha_local
SIMULATOR_DELAY_MS=1000
SIMULATOR_FAIL_ENABLED=false
ORDERLAB_VARIANT=A
ORDERLAB_WORKER_CONCURRENCY=16
ORDERLAB_NOTIFICATION_CPU_WORK_ITERATIONS=0
```

Em banco existente, preserve as credenciais originais: mudar o `.env` não altera usuários de um volume já inicializado. Não versione senhas reais: o `.env` fica fora do Git (`.gitignore`). O `.env.example` ainda contém placeholders e não inclui Grafana e cenários; use o exemplo completo acima ao preencher seu `.env`.

### 3. Banco de dados: condição para a primeira execução

O esquema é criado pelo Flyway na inicialização da API: as migrações `V1` a `V4` (`src/main/resources/db/migration`) são aplicadas automaticamente em um volume vazio. Em seguida, `spring.jpa.hibernate.ddl-auto: validate` confere se as tabelas correspondem às entidades, sem criá-las nem alterá-las.

Um volume vazio, portanto, não exige preparação manual: basta subir o ambiente. O Compose cria apenas o usuário de monitoramento do exporter (`docker/postgres/init`). Não substitua `validate` por `create` sobre um banco com dados.

### 4. Construir as imagens

Encerre as aplicações no IntelliJ para liberar as portas. O Compose usa imagens publicadas com versão fixa (`loujrdocker/orderlab-app:0.2.0`, que atende às variantes A e B, e `loujrdocker/notification-simulator-app:0.1.1`; os pilotos da Variante A usaram `orderlab-app:0.1.3`); para apenas executar, basta baixá-las. Para gerar uma nova versão após alterar código, construa a partir de um commit limpo, com uma tag nova e o commit gravado na imagem:

```bash
docker compose config --quiet
docker compose pull orderlab notification-simulator
# nova versão (ex.: 0.2.1), na pasta do projeto alterado:
docker build --network=host --label org.opencontainers.image.revision=$(git rev-parse HEAD) -t loujrdocker/orderlab-app:0.2.1 .
docker push loujrdocker/orderlab-app:0.2.1
docker image inspect loujrdocker/orderlab-app:0.2.1 --format '{{index .Config.Labels "org.opencontainers.image.revision"}}'
```

Depois, atualize a tag no `docker-compose.yaml` e faça commit. Nunca sobrescreva uma tag já usada em medições. Alterações fora de `pom.xml` e `src/` (README, `.env`, Compose) não mudam as imagens e não exigem nova versão.

Os Dockerfiles compilam o JAR com Maven 3.9/JDK 21 e executam com JRE 21. A construção usa `-DskipTests`: não executa os testes, mas compila o código de teste.

O uso de `--network=host` registra a solução usada neste ambiente WSL para a falha de DNS durante o build. Não é requisito universal das aplicações. A rede dos serviços em execução continua sendo a rede padrão do Compose.

### 5. Iniciar e conferir

```bash
docker compose up -d --no-build
docker compose ps -a
docker compose logs -f orderlab notification-simulator
```

`Ctrl+C` encerra apenas a visualização dos logs. O OrderLab aguarda o banco saudável, mas apenas o início do contêiner do simulador; aguarde a inicialização das duas aplicações antes das requisições.

| Serviço | Acesso pelo computador |
| --- | --- |
| OrderLab | http://localhost:9090 |
| Simulador | http://localhost:9091 |
| Prometheus | http://localhost:9092 |
| Grafana | http://localhost:3000 |
| PostgreSQL | localhost:5432 |

Na rede Docker, a API usa `orderlab-db:5432` e `http://notification-simulator:9091`. O Grafana usa `http://prometheus:9090`. As variáveis do Compose sobrescrevem os endereços locais do `application.yaml`.

## API e verificação funcional

Endpoints implementados: `POST /api/v1/orders` (criação), `GET /api/v1/orders/{id}` (consulta por identificador), `GET /api/v1/orders?page=0&size=20&sort=id` (listagem paginada, filtro opcional `customerName`), `GET /api/v1/orders/notification-status?notificationStatus=COMPLETED` (pedidos por estado da notificação) e `GET /api/v1/orders/{id}/notification` (estado da notificação do pedido; 404 se não houver).

```bash
curl -i -X POST http://localhost:9090/api/v1/orders \
  -H 'Content-Type: application/json' \
  -d '{"customerName":"piloto-manual-001","customerEmail":"cliente@example.com","items":[{"description":"Produto de teste","quantity":2,"unitPrice":100.00}]}'
```

O esperado no cenário de sucesso é HTTP 201, pedido com identificador, itens e total 200.00. O header `Idempotency-Key` é enviado pelo OrderLab ao simulador; não é necessário adicioná-lo ao POST de pedidos.

Confira a tarefa diretamente no banco:

```bash
docker compose exec orderlab-db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

```sql
SELECT t.id, t.order_id, t.status, t.attempts, t.last_error
FROM notification_tasks t
JOIN orders o ON o.id = t.order_id
WHERE o.customer_name = 'piloto-manual-001'
ORDER BY t.id DESC;
```

Em condições normais, a tarefa termina `COMPLETED` com uma tentativa. HTTP 201 sozinho não comprova sucesso da notificação. Use `\q` para sair do psql.

## Prometheus e Grafana

Cada serviço expõe um meio próprio de confirmar que subiu saudável. As portas abaixo já são as publicadas no computador (a porta interna do contêiner pode ser outra; o `docker-compose.yaml` faz o mapeamento).

| Serviço | Verificação de saúde (host) | Métricas coletadas (host) | Job no Prometheus |
| --- | --- | --- | --- |
| OrderLab | http://localhost:9090/actuator/health | http://localhost:9090/actuator/prometheus | `orderlab` |
| Simulador | http://localhost:9091/actuator/health | http://localhost:9091/actuator/prometheus | `notification-simulator` |
| PostgreSQL | `pg_isready` via healthcheck (`docker compose ps` mostra `healthy`) | via `postgres-exporter` | `postgres` (métrica `pg_up`) |
| Prometheus | http://localhost:9092/-/healthy e `/-/ready` | — | — |
| Grafana | http://localhost:3000/api/health | — | — |
| postgres-exporter | — | http://localhost:9187/metrics | `postgres` |

O OrderLab também expõe http://localhost:9090/actuator/info com a variante e os parâmetros em execução (`variant`, `worker-concurrency`, `retry-max-attempts`, `cpu-work-iterations`). Na Variante B, o worker publica as métricas `orderlab_worker_inflight`, `orderlab_worker_concurrency`, `orderlab_worker_claimed_total` e `orderlab_worker_errors_total`.

Pelo Prometheus, confirme se cada alvo foi coletado com sucesso. A página http://localhost:9092/targets lista cada job com `Health: up`; a mesma informação vem pela API HTTP:

```bash
curl -s http://localhost:9092/api/v1/targets | grep -E '"job"|"health"'
```

Em PromQL, a métrica `up` vale `1` quando o último scrape do alvo teve sucesso (a coleta é feita a cada 5 s):

```promql
up
up{job="orderlab"}
up{job="notification-simulator"}
up{job="postgres"}
```

`up{job="postgres"}` mede o exporter; a conexão real com o banco é `pg_up = 1`. Como o PostgreSQL não expõe HTTP, o sinal canônico da sua saúde continua sendo o healthcheck do Compose.

No Grafana, entre com usuário `admin` e a senha `GRAFANA_ADMIN_PASSWORD` da primeira inicialização do volume. Alterar a variável depois não redefine automaticamente a senha já armazenada.

A fonte Prometheus é provisionada automaticamente, mas não há dashboards provisionados. Em Explore, selecione Prometheus e consulte:

```promql
up
```

Memória heap em MiB, por aplicação:

```promql
sum by (application) (jvm_memory_used_bytes{area="heap"}) / 1024 / 1024
```

CPU reportada pelo processo Java:

```promql
process_cpu_usage{application="orderlab"} * 100
```

A heap não representa a memória total do processo ou contêiner. Essa configuração não coleta métricas detalhadas do PostgreSQL ou de todos os contêineres. P95/P99 das requisições continuam sendo coletados pelo k6. Os pilotos anteriores à mudança de computador/ambiente devem ser identificados separadamente.

## Rotina de operação

Depois de alterar código, dependências ou `application.yaml`, gere uma nova versão da imagem conforme a etapa 4, atualize a tag no Compose e reaplique `docker compose up -d --no-build`.

Depois de alterar atraso/falha no `.env`:

```bash
docker compose up -d --no-build notification-simulator
```

Isso recria o simulador quando o ambiente muda e elimina sua memória de idempotência. `docker compose restart` sozinho não reaplica novas variáveis do `.env`.

Para trocar a variante da API sem recriar banco e simulador:

```bash
ORDERLAB_VARIANT=B docker compose up -d --no-deps --force-recreate orderlab
ORDERLAB_VARIANT=A docker compose up -d --no-deps --force-recreate orderlab
curl -s localhost:9090/actuator/info
```

A variável informada no comando tem prioridade sobre o `.env`; sem ela, vale o `ORDERLAB_VARIANT` do `.env` (padrão `A`). Na Variante B, o log da API mostra `Notification worker started`. Tarefas `PENDING` deixadas pela B não são processadas pela A; para medições, recrie o ambiente (`--fresh` do pacote k6).

Depois de editar o arquivo montado do Prometheus:

```bash
docker compose restart prometheus
```

Depois de editar o provisionamento do Grafana:

```bash
docker compose restart grafana
```

Para encerrar preservando os volumes:

```bash
docker compose down
```

Não use `down -v` para uma parada normal: essa opção remove os volumes. Preserve o nome do projeto Compose para reutilizar os volumes existentes.

## Execução pelo IntelliJ ou Maven

Como alternativa, mantenha apenas o PostgreSQL em Docker e execute as duas aplicações localmente, sem disputar portas com suas versões em contêineres. O OrderLab precisa de JDK 21, banco preparado e variáveis `POSTGRES_DB`, `POSTGRES_USER` e `POSTGRES_PASSWORD` na configuração de execução. O `.env` do Compose não é carregado automaticamente pela aplicação Java local.

```bash
docker compose stop orderlab notification-simulator prometheus grafana
docker compose up -d orderlab-db
chmod +x mvnw
./mvnw spring-boot:run
```

Inicie também o simulador conforme seu README. No PowerShell, use `.\mvnw.cmd spring-boot:run`. O YAML local usa banco em `localhost:5432` e simulador em `localhost:9091`. A coleta Prometheus incluída aponta para nomes Docker e não atende automaticamente aplicações locais.

## Diagnóstico

| Sintoma | Verificação |
| --- | --- |
| `Dockerfile: no such file` | Conferir `build.context` e nome do Dockerfile |
| `Temporary failure in name resolution` no Maven | Verificar DNS do WSL, contêiner e construtor; a falha precede a compilação |
| `additional privileges requested` | Usar `docker build --network=host` conforme a etapa 4 |
| `No such image` | Conferir a tag no Compose e executar `docker compose pull` |
| `not a directory` em montagem | Conferir extensão `.yml`, caminho e tipo de arquivo com `ls -ld` |
| Serviço `Exited` | Consultar `docker compose logs --tail=100 NOME_DO_SERVICO` |
| Alvo Prometheus `DOWN` | Verificar logs, endpoint de métricas e endereço interno configurado |
| API falha em banco novo | Conferir nos logs da API a aplicação das migrações Flyway `V1` a `V4` |
| Variante diferente da esperada | Conferir `ORDERLAB_VARIANT` no `environment` do Compose e em `docker compose exec orderlab printenv`; confirmar em `/actuator/info` |

## Limites e próximos passos

- Ampliar verificações automatizadas do fluxo e das transações para C; o build Docker não executa os testes (`./mvnw verify` executa, inclusive os de integração com Docker ativo).
- Fixar o protocolo da coleta oficial (aquecimento, taxas, duração, repetições) com base no piloto da Variante A.
- Usar, na coleta oficial, um único commit e versões de imagem fixas para A, B e C.
- Desenvolver B e C sem atribuir às falhas do banco compartilhado um isolamento que a extração não fornece.

Autenticação, pagamentos, estoque, catálogo e envio real de e-mail ficam fora do escopo atual. A preparação computacional adicional da notificação está implementada para B e C (`NotificationPreparer`, `ORDERLAB_NOTIFICATION_CPU_WORK_ITERATIONS`, desligada por padrão); o valor do cenário de CPU alta será calibrado no piloto da Variante B.

## Contexto acadêmico

Projeto de apoio ao TCC do MBA em Engenharia de Software da USP/Esalq, de Lourival Oliveira e Silva Júnior, sob orientação de Renato Godoi da Cruz. O escopo e o protocolo poderão receber ajustes após revisão acadêmica.

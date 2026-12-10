# Estratégia de variantes (padrão Strategy) e a base de testes

Documento de apoio à documentação dos **testes das variantes A, B e C**. Explica *por que* o
padrão **Strategy** foi adotado, como ele é aplicado no OrderLab e, sobretudo, **como essa
escolha sustenta a estratégia de testes** do experimento do TCC («Evolução de monólito para
microsserviços»).

> Visão resumida equivalente no [`README.md`](../README.md), seção
> *Estratégia de variantes (padrão Strategy)*. O contrato em código está documentado no
> Javadoc de `com.viratech.dispatch.NotificationDispatcher`.

---

## 1. Contexto: o que realmente varia entre A, B e C

O experimento compara três organizações de processamento da notificação de pedido:

| Variante | Organização | Situação |
| --- | --- | --- |
| **A** | Monólito com tentativa **síncrona** no caminho da requisição | Implementada |
| **B** | Processamento **assíncrono no mesmo processo** | Planejada |
| **C** | Processamento em **serviço separado** (worker) | Planejada |

O ponto-chave: **o "o quê" não muda** — a notificação sempre sai, a tarefa sempre termina em
`COMPLETED`/`FAILED` e o efeito é equivalente. **O que muda é o "como" e o "quando"** do
processamento. Essa é exatamente a condição em que o padrão Strategy se aplica.

## 2. O problema antes do Strategy

Originalmente o `OrderService` dependia **diretamente** do serviço concreto de notificação e o
chamava de forma síncrona e incondicional:

```java
// ANTES: ponto de variação soldado no fluxo de criação
private final NotificationService notificationService;
...
notificationService.process(result.notificationTaskId());
```

Consequências: o "como processar" estava **fixo em tempo de compilação**, não havia como trocar
A/B/C sem editar o `OrderService`, e o teste não tinha como variar a estratégia sem variar o
fluxo.

## 3. A decisão: Strategy como ponto de troca

A decisão foi isolada atrás de uma abstração única:

```java
// OrderService: não conhece a variante; apenas entrega a tarefa para processamento
private final NotificationDispatcher notificationDispatcher;
...
notificationDispatcher.dispatch(result.notificationTaskId());
```

```java
// Contrato comum a todas as variantes
public interface NotificationDispatcher {
    void dispatch(Long taskId);
}
```

A implementação concreta é escolhida **em inicialização**, pela propriedade
`orderlab.variant` (configurada em `application.yaml`), por meio de
`@ConditionalOnProperty`:

```java
@Service
@ConditionalOnProperty(prefix = "orderlab", name = "variant",
                       havingValue = "A", matchIfMissing = true)
public class SynchronousNotificationDispatcher implements NotificationDispatcher {
    @Override public void dispatch(Long taskId) {
        notificationService.process(taskId);   // Variante A = delega (mesma lógica de antes)
    }
}
```

| Variante | Implementação do dispatcher | Seleção |
| --- | --- | --- |
| A (atual) | `SynchronousNotificationDispatcher` | `havingValue = "A"`, `matchIfMissing = true` |
| B (planejada) | dispatcher assíncrono no mesmo processo | `havingValue = "B"` |
| C (planejada) | dispatcher que delega a serviço separado | `havingValue = "C"` |

**Benefício central:** trocar de variante é **mudança de configuração**, não de código. É o
princípio **Aberto-Fechado (Open/Closed — OCP)** do SOLID: o módulo de criação de pedidos
permanece fechado para modificação e aberto para extensão por novas variantes.

### Variante A — estado atual

A Variante A é **conservadora de comportamento**: `dispatch(taskId)` apenas delega para
`NotificationService.process(taskId)`. A introdução do Strategy foi um *refactoring* que
preserva 100% do comportamento anterior — **sem** assincronia, retry ou persistência.

## 4. Contrato exigido de qualquer variante (para manter equivalência)

Para que os testes de equivalência funcionem "iguais" entre A/B/C, toda implementação de
`NotificationDispatcher` deve:

1. Assumir que a tarefa **já foi persistida como `PENDING`** e a transação de criação,
   **confirmada antes** do despacho.
2. Conduzir a tarefa a um **estado terminal** (`COMPLETED`/`FAILED`) reutilizando
   `NotificationService` / `NotificationTaskService`.
3. **Não alterar o resultado final** — o único ponto de divergência permitido é o
   **momento** da conclusão.

## 5. Como o Strategy sustenta a base de testes

A equivalência funcional entre variantes é possível *porque* o Strategy mantém a
**assinatura do fluxo estável** (`OrderService.createOrder` → `dispatch`). Sobre isso, a
infraestrutura de teste é:

| Artefato | Papel | Depende da variante? |
| --- | --- | --- |
| `OrderlabPostgresContainer` | Contêiner **singleton** `postgres:18` compartilhado (mesmo motor do `docker-compose`), iniciado uma vez por JVM | **Não** — é só o banco |
| `PostgresTestbase` | Base que injeta via `@DynamicPropertySource`: datasource do contêiner, **Flyway habilitado**, `ddl-auto=validate`, dialeto PostgreSQL e **`orderlab.variant = A`** | Fixa **A** hoje |
| `PostgresMigrationsTest` | Prova que as migrations V1–V3 produzem schema **compatível com as entidades** (`validate`) e aceitam escrita/leitura sobre Postgres real | **Não** — variante-agnóstico |
| `VariantAFunctionalEquivalenceTest` | Percorre os cenários do simulador e afirma o **estado final** da tarefa | **Sim** — é sobre o dispatcher |

### 5.1 `PostgresMigrationsTest` — vale para A, B e C

Como schema e migrations **não dependem** do dispatcher, este teste **não muda** quando B/C
forem implementadas. Ele é a garantia de que o banco compartilhado (planejado até para C)
continua compatível com as entidades em qualquer variante.

### 5.2 Testando cada variante (regra prática)

Como `@ConditionalOnProperty` é resolvido **na subida do contexto Spring**, a variante é
definida **por contexto**, não por invocação de um `@ParameterizedTest`. Para exercitar B/C:

- subir um **contexto com `orderlab.variant=B`** (ex.: nova classe de teste ou
  `@SpringBootTest(properties = "orderlab.variant=B")`). Como o contêiner é singleton, o
  **mesmo PostgreSQL é reaproveitado** entre contextos.
- o **estado final esperado é o mesmo**; o que muda é o **timing**:
  - **A** (síncrona): ao retornar de `createOrder`, o estado já está terminal no banco.
  - **B/C** (assíncronas): logo após `createOrder` a tarefa pode estar `PENDING`/`PROCESSING`;
    o teste deve **aguardar o estado terminal** (polling/Awaitility) antes de afirmar.

> Estratégia recomendada: extrair uma base `FunctionalEquivalenceTestBase` com um helper
> `waitForTerminalState(taskId)`; subclasses concretas só fixam a variante (`A`, `B`, `C`) e
> reutilizam o mesmo eixo de cenários (`SUCCESS`, `HTTP_FAILURE`, `UNREACHABLE`).

### 5.3 Execução

```bash
# Testes de integração (Postgres real via Testcontainers)
./mvnw -Dtest=PostgresMigrationsTest,VariantAFunctionalEquivalenceTest verify
```

Em **Linux/WSL**, o perfil Maven `disable-ryuk-on-linux` (em `pom.xml`) cuida de dois pontos do
Testcontainers: desativa o **Ryuk** (a limpeza fica a cargo do shutdown hook da JVM sobre o
contêiner singleton) e força `TESTCONTAINERS_HOST_OVERRIDE=127.0.0.1` (evita o mismatch
`::1` vs `127.0.0.1` na resolução de `localhost`). Em Windows nativo com Docker Desktop esse
perfil não é ativado.

## 6. Limitações a registrar (transparência para o estudo)

- **Variante C é mudança de topologia, não só de Strategy.** Na ponta da API, o Strategy cobre
  o despacho (publicar/outbox), mas a extração em microsserviço traz deployable separado,
  transporte/broker, confiabilidade distribuída e observabilidade trans-processo — que a
  interface **não resolve sozinha**. Para B/C, os recursos de CPU/memória e a concorrência
  devem ser mantidos **equivalentes** na comparação.
- **O contrato `dispatch(Long taskId)` pressupõe reidratação pelo `id`** (banco compartilhado /
  outbox). Uma Variante C com **banco próprio** exigiria enriquecer a mensagem com o *payload*.
- **Equivalência ≠ desempenho.** O Strategy garante que os **estados finais** são comparáveis
  (pré-requisito para medir); a medição de latência/vazão é feita pelo piloto de carga
  (k6), não por estes testes.

## 7. Referências cruzadas

- [`README.md`](../README.md) — *Estratégia de variantes*, *Fluxo implementado*, *Prometheus e Grafana*.
- Javadoc de `com.viratech.dispatch.NotificationDispatcher` — contrato e topologia por variante.
- `src/test/java/com/viratech/integration/` — `OrderlabPostgresContainer`, `PostgresTestbase`,
  `PostgresMigrationsTest`, `VariantAFunctionalEquivalenceTest`.
- Piloto de carga (k6) A/B/C — protocolo de coleta de desempenho do estudo.
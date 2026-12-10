package com.viratech.integration;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;

/**
 * Condi\u00e7\u00e3o JUnit 5 que desabilita classes de teste que dependem do contenedor
 * PostgreSQL (Testcontainers) quando n\u00e3o h\u00e1 um ambiente Docker dispon\u00edvel na m\u00e1quina.
 *
 * <p>Assim os testes que herdam de {@link PostgresTestbase} s\u00e3o pulados (e n\u00e3o
 * falham) em ambientes sem Docker \u2014 como o build local \u2014, mas continuam sendo
 * executados integralmente em ambientes que possuem Docker (por exemplo, o CI).
 *
 * <p>A avalia\u00e7\u00e3o ocorre no ciclo de vida da classe, antes do carregamento do
 * contexto Spring e antes do disparo de {@code @DynamicPropertySource}, o que evita
 * que o bloco est\u00e1tico de {@link OrderlabPostgresContainer} (que inicia o contenedor)
 * seja acionado e lance {@code ExceptionInInitializerError} na aus\u00eancia de Docker.
 */
public class RequiresDockerCondition implements ExecutionCondition {

    private static volatile Boolean dockerAvailable;

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        if (dockerAvailable == null) {
            dockerAvailable = DockerClientFactory.instance().isDockerAvailable();
        }

        return dockerAvailable
                ? ConditionEvaluationResult.enabled("Ambiente Docker disponivel")
                : ConditionEvaluationResult.disabled(
                        "Docker indisponivel - pulando testes que exigem o contenedor PostgreSQL");
    }
}

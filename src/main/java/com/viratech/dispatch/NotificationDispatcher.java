package com.viratech.dispatch;

/**
 * Ponto de extensao que isola COMO a notificacao e processada em cada variante.
 *
 * <ul>
 *   <li>Variante A: processamento sincrono no caminho da requisicao HTTP
 *       ({@link SynchronousNotificationDispatcher}).</li>
 *   <li>Variante B (futura): processamento em segundo plano no mesmo processo da API.</li>
 *   <li>Variante C (futura): processamento em servico separado.</li>
 * </ul>
 *
 * As variantes devem manter resultado final equivalente; apenas o momento de
 * conclusao da notificacao difere. Isso permite que os testes de equivalencia
 * funcional sejam parametrizados por variante sem alterar o corpo do teste.
 *
 * <h2>Selecao da variante (Aberto/Fechado)</h2>
 * As implementacoes sao beans condicionais escolhidos pela propriedade
 * {@code orderlab.variant} ({@code application.yaml}) por meio de
 * {@code @ConditionalOnProperty}. O {@code OrderService} depende apenas desta
 * interface, portanto adicionar B ou C nao altera o fluxo de criacao de
 * pedidos: trocar de variante e mudanca de configuracao, nao de codigo
 * (principio Aberto/Fechado do SOLID). Ver a secao
 * "Estrategia de variantes (padrao Strategy)" no README.md.
 *
 * <h2>Contrato da implementacao</h2>
 * <ul>
 *   <li>A tarefa ja foi persistida como {@code PENDING} e a transacao de
 *       criacao foi confirmada antes do despacho.</li>
 *   <li>A implementacao deve conduzir a tarefa a um estado terminal
 *       ({@code COMPLETED}/{@code FAILED}) reutilizando {@code NotificationService}
 *       e {@code NotificationTaskService}, preservando o resultado final
 *       equivalente entre variantes.</li>
 *   <li>O unico ponto de divergencia permitido e o momento da conclusao.</li>
 * </ul>
 *
 * <h2>Variantes e topologia</h2>
 * <ul>
 *   <li><b>A</b>: processa na mesma thread da requisicao; ao retornar o HTTP, o
 *       estado final ja esta refletido no banco.</li>
 *   <li><b>B</b>: processa em segundo plano no mesmo processo; a conclusao pode
 *       ocorrer depois do retorno do HTTP, entao o teste deve aguardar o estado
 *       terminal antes de afirmar.</li>
 *   <li><b>C</b>: na ponta da API apenas entrega a tarefa (broker ou padrao
 *       outbox); o processamento ocorre em servico separado. A extracao em
 *       microsservico e uma mudanca de topologia (deployable separado,
 *       transporte e confiabilidade distribuida) que esta interface nao cobre
 *       sozinha. Alem disso, o contrato {@code dispatch(Long taskId)} pressupoe
 *       reidratacao da tarefa pelo identificador (banco compartilhado); uma
 *       Variante C com banco proprio exigiria enriquecer a mensagem com o
 *       payload.</li>
 * </ul>
 *
 * @see SynchronousNotificationDispatcher
 */
public interface NotificationDispatcher {

    void dispatch(Long taskId);
}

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
 */
public interface NotificationDispatcher {

    void dispatch(Long taskId);
}

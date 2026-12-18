-- Variantes B e C: nova tentativa agendada e recuperacao de tarefas.
-- next_attempt_at NULL = elegivel imediatamente (tarefas novas e as criadas pela Variante A).
ALTER TABLE notification_tasks
    ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE;

-- Indice parcial para a busca do worker: so as tarefas ainda nao terminadas.
CREATE INDEX idx_notification_tasks_claimable
    ON notification_tasks (id)
    WHERE status IN ('PENDING', 'PROCESSING');

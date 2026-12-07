package dev.lucio.triage.jobs;

import dev.lucio.triage.triage.TriageResult;

/** Unidade de trabalho executada pela fila; separada para permitir testes de retry/DLQ. */
@FunctionalInterface
public interface TriageJobProcessor {

    TriageResult process(TriageJob job) throws Exception;
}

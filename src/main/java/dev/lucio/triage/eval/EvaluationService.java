package dev.lucio.triage.eval;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.lucio.triage.domain.Category;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.triage.TriageResult;
import dev.lucio.triage.triage.TriageService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.List;

/**
 * Avaliação offline com dataset sintético rotulado: mede acurácia de
 * categoria/prioridade, precisão e recall do escalonamento humano e
 * cobertura de citações. Serve para regressão ao trocar provider/modelo.
 */
@Service
public class EvaluationService {

    public record EvalCase(String subject, String body, Category expectedCategory,
                           Priority expectedPriority, boolean expectedHumanReview) {
    }

    public record CaseResult(String subject, Category expectedCategory, Category predictedCategory,
                             Priority expectedPriority, Priority predictedPriority,
                             boolean expectedHumanReview, boolean predictedHumanReview,
                             double confidence, boolean hasCitations, double topRetrievalScore) {
    }

    public record EvaluationReport(int totalCases, double categoryAccuracy, double priorityAccuracy,
                                   double escalationPrecision, double escalationRecall,
                                   double citationCoverage, double averageConfidence,
                                   double humanReviewRate, double averageTopRetrievalScore,
                                   List<CaseResult> cases) {
    }

    private final TriageService triageService;
    private final ObjectMapper objectMapper;

    public EvaluationService(TriageService triageService, ObjectMapper objectMapper) {
        this.triageService = triageService;
        this.objectMapper = objectMapper;
    }

    public EvaluationReport run() {
        List<EvalCase> cases = loadDataset();
        List<CaseResult> results = cases.stream().map(evalCase -> {
            TriageResult result = triageService.triage(evalCase.subject(), evalCase.body(), null, false);
            double topScore = result.retrievedChunks().isEmpty()
                    ? 0 : result.retrievedChunks().get(0).score();
            return new CaseResult(evalCase.subject(), evalCase.expectedCategory(), result.category(),
                    evalCase.expectedPriority(), result.priority(),
                    evalCase.expectedHumanReview(), result.needsHumanReview(),
                    result.confidence(), !result.citations().isEmpty(), round(topScore));
        }).toList();

        int total = results.size();
        double categoryAccuracy = ratio(results.stream()
                .filter(r -> r.expectedCategory() == r.predictedCategory()).count(), total);
        double priorityAccuracy = ratio(results.stream()
                .filter(r -> r.expectedPriority() == r.predictedPriority()).count(), total);
        long truePositives = results.stream()
                .filter(r -> r.expectedHumanReview() && r.predictedHumanReview()).count();
        long falsePositives = results.stream()
                .filter(r -> !r.expectedHumanReview() && r.predictedHumanReview()).count();
        long falseNegatives = results.stream()
                .filter(r -> r.expectedHumanReview() && !r.predictedHumanReview()).count();
        double precision = ratio(truePositives, truePositives + falsePositives);
        double recall = ratio(truePositives, truePositives + falseNegatives);
        double citationCoverage = ratio(results.stream().filter(CaseResult::hasCitations).count(), total);
        double averageConfidence = results.stream().mapToDouble(CaseResult::confidence).average().orElse(0);
        double humanReviewRate = ratio(results.stream().filter(CaseResult::predictedHumanReview).count(), total);
        double averageTopRetrievalScore = results.stream()
                .mapToDouble(CaseResult::topRetrievalScore).average().orElse(0);

        return new EvaluationReport(total, round(categoryAccuracy), round(priorityAccuracy),
                round(precision), round(recall), round(citationCoverage), round(averageConfidence),
                round(humanReviewRate), round(averageTopRetrievalScore), results);
    }

    private List<EvalCase> loadDataset() {
        try (InputStream input = new ClassPathResource("eval/tickets-eval.json").getInputStream()) {
            return objectMapper.readValue(input, new TypeReference<>() {
            });
        } catch (Exception ex) {
            throw new IllegalStateException("Não foi possível carregar o dataset de avaliação", ex);
        }
    }

    private double ratio(long numerator, long denominator) {
        return denominator == 0 ? 0 : (double) numerator / denominator;
    }

    private double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}

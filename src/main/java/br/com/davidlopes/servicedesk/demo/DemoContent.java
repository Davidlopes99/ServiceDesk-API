package br.com.davidlopes.servicedesk.demo;

import java.util.Map;
import java.util.Set;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

/** Public workspace inputs use only fictional choices. Normal tickets retain free text. */
public final class DemoContent {
    private static final Map<String, String> SCENARIOS = Map.of(
            "Practice printer issue", "The fictional office printer is unavailable.",
            "Problema na impressora de teste", "A impressora fictícia do escritório está indisponível.",
            "Practice network issue", "The fictional workstation cannot connect to the network.",
            "Problema de rede de teste", "A estação fictícia não consegue acessar a rede.");
    private static final Set<String> COMMENTS = Set.of(
            "I checked the fictional issue.", "The test issue has been verified.",
            "Verifiquei o problema fictício.", "O problema de teste foi verificado.");

    private DemoContent() {}

    public static void ticket(String title, String description) {
        if (WorkspaceScope.active() && !description.equals(SCENARIOS.get(title)))
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
    }

    public static void comment(String body) {
        if (WorkspaceScope.active() && !COMMENTS.contains(body))
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
    }
}

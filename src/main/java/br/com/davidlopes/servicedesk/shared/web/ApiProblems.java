package br.com.davidlopes.servicedesk.shared.web;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

@Component
public class ApiProblems {

    private final JsonMapper json;

    public ApiProblems(JsonMapper json) {
        this.json = json;
    }

    public enum Kind {
        VALIDATION_ERROR(400, "Entrada inválida", "Revise os dados enviados."),
        AUTHENTICATION_REQUIRED(401, "Autenticação necessária", "Entre com sua conta para continuar."),
        INVALID_CREDENTIALS(401, "Credenciais inválidas", "Não foi possível autenticar com os dados informados."),
        ACCESS_DENIED(403, "Acesso proibido", "A operação não está disponível para esta conta."),
        INVALID_CSRF_TOKEN(403, "Token CSRF inválido", "Obtenha um token da sessão atual e tente novamente."),
        REGISTRATION_DISABLED(403, "Cadastro indisponível", "O cadastro está desabilitado neste ambiente."),
        NOT_FOUND(404, "Recurso inexistente", "O recurso solicitado está indisponível."),
        DEMO_LIMIT(429, "Limite da demonstração", "Aguarde ou reinicie a demonstração para continuar."),
        DEMO_UNAVAILABLE(503, "Demonstração indisponível", "Tente novamente após a recuperação do serviço."),
        METHOD_NOT_ALLOWED(405, "Método não permitido", "Verifique o método HTTP da operação."),
        EMAIL_UNAVAILABLE(409, "E-mail indisponível", "Não foi possível cadastrar este e-mail."),
        TICKET_VERSION_CONFLICT(409, "Conflito no chamado",
                "O chamado mudou durante a operação. Atualize a consulta e tente novamente se a ação ainda estiver disponível."),
        TICKET_STATE_CONFLICT(409, "Conflito no chamado", "O estado atual do chamado não permite a operação."),
        UNSUPPORTED_MEDIA_TYPE(415, "Mídia incompatível", "Use o tipo de conteúdo esperado pela operação."),
        REQUEST_REJECTED(400, "Requisição recusada", "Verifique a requisição e tente novamente."),
        INTERNAL_ERROR(500, "Erro interno", "Não foi possível concluir a operação.");

        final int status;
        final String title;
        final String detail;

        Kind(int status, String title, String detail) {
            this.status = status;
            this.title = title;
            this.detail = detail;
        }
    }

    public record FieldIssue(String field, String code, String message) {
    }

    public static final class Failure extends RuntimeException {
        private final Kind kind;

        public Failure(Kind kind) {
            super(kind.name());
            this.kind = kind;
        }

        Kind kind() { return kind; }
    }

    ProblemDetail body(HttpServletRequest request, HttpStatusCode status) {
        Kind kind = switch (status.value()) {
            case 400 -> Kind.VALIDATION_ERROR;
            case 401 -> Kind.AUTHENTICATION_REQUIRED;
            case 403 -> Kind.ACCESS_DENIED;
            case 404 -> Kind.NOT_FOUND;
            case 405 -> Kind.METHOD_NOT_ALLOWED;
            case 415 -> Kind.UNSUPPORTED_MEDIA_TYPE;
            default -> status.is4xxClientError() ? Kind.REQUEST_REJECTED : Kind.INTERNAL_ERROR;
        };
        ProblemDetail problem = body(request, kind, List.of());
        problem.setStatus(status.value());
        return problem;
    }

    ProblemDetail body(HttpServletRequest request, Kind kind, List<FieldIssue> issues) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(kind.status), kind.detail);
        problem.setTitle(kind.title);
        String type = switch (kind) {
            case TICKET_VERSION_CONFLICT, TICKET_STATE_CONFLICT -> "ticket-conflict";
            default -> kind.name().toLowerCase(Locale.ROOT).replace('_', '-');
        };
        problem.setType(URI.create("urn:servicedesk:problem:" + type));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", kind.name());
        problem.setProperty("requestId", request.getAttribute(RequestIdFilter.ATTRIBUTE));
        if (!issues.isEmpty()) {
            problem.setProperty("errors", issues);
        }
        return problem;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, Kind kind) throws IOException {
        response.setStatus(kind.status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        json.writeValue(response.getOutputStream(), body(request, kind, List.of()));
    }
}

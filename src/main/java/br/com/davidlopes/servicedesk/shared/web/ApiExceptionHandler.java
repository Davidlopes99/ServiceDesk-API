package br.com.davidlopes.servicedesk.shared.web;

import java.util.Comparator;
import java.util.List;
import java.sql.SQLException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.persistence.OptimisticLockException;

import org.hibernate.StaleObjectStateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private final ApiProblems problems;

    ApiExceptionHandler(ApiProblems problems) {
        this.problems = problems;
    }

    @ExceptionHandler(ApiProblems.Failure.class)
    ResponseEntity<Object> expected(ApiProblems.Failure error, HttpServletRequest request) {
        var headers = new HttpHeaders();
        if (error.kind() == ApiProblems.Kind.DEMO_LIMIT) headers.set("Retry-After", "60");
        return response(problems.body(request, error.kind(), List.of()), headers);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> unexpected(Exception error, HttpServletRequest request) {
        Throwable root = error;
        String sqlState = "-";
        // The transaction proxy has already unwound. Commit can wrap the ORM failure.
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof OptimisticLockingFailureException || cause instanceof OptimisticLockException
                    || cause instanceof StaleObjectStateException) {
                return response(problems.body(request, ApiProblems.Kind.TICKET_VERSION_CONFLICT, List.of()),
                        new HttpHeaders());
            }
            root = cause;
            if (cause instanceof SQLException databaseError) {
                sqlState = databaseError.getSQLState();
            }
        }
        LOG.error("requestId={} failure={} cause={} sqlState={}", request.getAttribute(RequestIdFilter.ATTRIBUTE),
                error.getClass().getSimpleName(), root.getClass().getSimpleName(), sqlState);
        return response(problems.body(request, ApiProblems.Kind.INTERNAL_ERROR, List.of()), new HttpHeaders());
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<ApiProblems.FieldIssue> issues = error.getBindingResult().getFieldErrors().stream()
                .map(field -> new ApiProblems.FieldIssue(field.getField(), field.getCode(),
                        switch (field.getField()) {
                            case "displayName" -> "Informe um nome de 2 a 80 caracteres.";
                            case "email" -> "Informe um e-mail válido de até 254 caracteres.";
                            case "password" -> "Informe pelo menos 12 caracteres e no máximo 72 bytes UTF-8.";
                            case "title" -> "Informe um título de 5 a 120 caracteres, sem caractere nulo.";
                            case "description" -> "Informe uma descrição de 10 a 4.000 caracteres, sem caractere nulo.";
                            case "priority" -> "Informe LOW, MEDIUM ou HIGH.";
                            case "categoryId" -> "Informe a categoria do chamado.";
                            case "page" -> "Informe uma página inteira maior ou igual a zero.";
                            case "size" -> "Informe um tamanho inteiro de 1 a 50.";
                            case "q" -> "Informe uma busca de 2 a 100 caracteres, sem caractere nulo.";
                            case "status" -> "Informe OPEN, IN_PROGRESS, RESOLVED ou CLOSED.";
                            case "targetStatus" -> "Informe RESOLVED ou CLOSED.";
                            case "offsetWithinLimit" -> "O produto de page por size deve ser no máximo 10.000.";
                            default -> "Revise este campo.";
                        }))
                .distinct()
                .sorted(Comparator.comparing(ApiProblems.FieldIssue::field).thenComparing(ApiProblems.FieldIssue::code))
                .toList();
        ProblemDetail problem = problems.body(((ServletWebRequest) request).getRequest(),
                ApiProblems.Kind.VALIDATION_ERROR, issues);
        return response(problem, headers);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception error, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return response(problems.body(((ServletWebRequest) request).getRequest(), status), headers);
    }

    private ResponseEntity<Object> response(ProblemDetail body, HttpHeaders source) {
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(source);
        headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        headers.setCacheControl("no-store");
        return new ResponseEntity<>(body, headers, HttpStatusCode.valueOf(body.getStatus()));
    }
}

package br.com.davidlopes.servicedesk.config;

import java.util.List;
import java.util.Map;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

@Configuration(proxyBeanMethods = false)
@Profile("local & !public-demo")
class OpenApiConfig {
    private static final String API = "/api/v1";
    private static final String AUTH = API + "/auth";
    private static final String TICKETS = API + "/tickets";
    private static final String TICKET = TICKETS + "/{ticketId}";
    private static final String JSON = "application/json";
    private static final Map<Integer, String> ERRORS = Map.of(
            400, "Invalid input (VALIDATION_ERROR)",
            401, "Authentication required or invalid credentials",
            403, "Forbidden, invalid CSRF token or registration disabled",
            404, "Resource missing or outside the session scope",
            409, "State conflict, version conflict or unavailable email",
            415, "Unsupported media type",
            500, "Unexpected failure (INTERNAL_ERROR)");

    @Bean
    OpenAPI serviceDeskOpenApi() {
        return new OpenAPI().info(new Info().title("ServiceDesk API").version("1.0")
                .description("Ticket workflow with session cookies and resource-scoped authorization. "
                        + "Use GET /api/v1/auth/csrf and authorize X-CSRF-TOKEN before writes. "
                        + "Refresh that token after login. The browser sends JSESSIONID on same-origin requests."))
                .servers(List.of(new Server().url("/")))
                .components(new Components()
                        .addSecuritySchemes("session", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE).name("JSESSIONID")
                                .description("HttpOnly cookie managed by the browser after login."))
                        .addSecuritySchemes("csrf", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER).name("X-CSRF-TOKEN")
                                .description("Copy token from GET /api/v1/auth/csrf for the current session.")));
    }

    @Bean
    OpenApiCustomizer describeServiceDesk() {
        return api -> {
            api.getComponents().addSchemas("ApiProblem", new ObjectSchema()
                    .addProperty("type", new StringSchema().format("uri"))
                    .addProperty("title", new StringSchema())
                    .addProperty("status", new IntegerSchema())
                    .addProperty("detail", new StringSchema())
                    .addProperty("instance", new StringSchema())
                    .addProperty("code", new StringSchema().example("TICKET_VERSION_CONFLICT"))
                    .addProperty("requestId", new StringSchema().format("uuid"))
                    .addProperty("errors", new io.swagger.v3.oas.models.media.ArraySchema().items(new ObjectSchema()
                            .addProperty("field", new StringSchema()).addProperty("code", new StringSchema())
                            .addProperty("message", new StringSchema())))
                    .required(List.of("type", "title", "status", "detail", "instance", "code", "requestId")));
            var paths = api.getPaths();
            describe(paths.get(AUTH + "/csrf").getGet(), "getCsrf", "Obtain the token for the current session",
                    200, false, false);
            describe(paths.get(AUTH + "/register").getPost(), "register", "Register a requester when registration is enabled",
                    201, false, true, 400, 403, 409, 415);
            describe(paths.get(AUTH + "/me").getGet(), "getSessionAccount", "Read the authenticated account",
                    200, true, false, 401);
            addSecurityRoutes(api);
            describe(paths.get(API + "/categories").getGet(), "listCategories", "List reference categories",
                    200, true, false, 401);
            Operation technicians = paths.get(API + "/administration/technicians").getGet();
            describe(technicians, "listTechnicians", "List technician names and identifiers as administrator",
                    200, true, false, 400, 401, 403);
            pagination(technicians);
            technicians.setDescription(technicians.getDescription()
                    + " Search q: empty or 2–80 characters after trimming, case-insensitive literal name substring.");
            Operation open = paths.get(TICKETS).getPost();
            describe(open, "openTicket", "Open a ticket as a requester", 201, true, true, 400, 401, 403, 404, 415);
            open.getResponses().get("201").addHeaderObject("Location", new Header().schema(new StringSchema()));
            Operation list = paths.get(TICKETS).getGet();
            describe(list, "listTickets", "Search and list tickets visible to the session", 200, true, false, 400, 401);
            pagination(list);
            describe(paths.get(TICKETS + "/summary").getGet(), "ticketSummary",
                    "Count visible tickets grouped by status", 200, true, false, 401);
            describe(paths.get(TICKET).getGet(), "getTicket", "Read a visible ticket", 200, true, false, 400, 401, 404);

            Operation assignment = paths.get(TICKET + "/assignments").getPost();
            describe(assignment, "assignTicket", "Assign an OPEN ticket. Use {} for self-assignment as technician, "
                    + "or assigneeId as administrator", 200, true, true, 400, 401, 403, 404, 409, 415);
            assignment.setRequestBody(body(JSON, new ObjectSchema()
                    .addProperty("assigneeId", new StringSchema().format("uuid")).additionalProperties(false), Map.of()));
            describe(paths.get(TICKET + "/transitions").getPost(), "transitionTicket",
                    "Resolve as assigned technician or administrator. Close as owning requester or administrator",
                    200, true, true, 400, 401, 403, 404, 409, 415);
            Operation add = paths.get(TICKET + "/comments").getPost();
            describe(add, "addComment", "Add plain text as owner, assigned technician or administrator before closure",
                    201, true, true, 400, 401, 403, 404, 409, 415);
            add.setRequestBody(body(JSON, new ObjectSchema().additionalProperties(false).addProperty("body",
                    new StringSchema().minLength(1).maxLength(2000).description("Length after trimming edge whitespace."))
                    .required(List.of("body")), Map.of("body", "Access works after signing in again.")));
            Operation comments = paths.get(TICKET + "/comments").getGet();
            describe(comments, "listComments", "List visible comments by createdAt and id ascending",
                    200, true, false, 400, 401, 404);
            pagination(comments);
            Operation history = paths.get(TICKET + "/history").getGet();
            describe(history, "listHistory", "List visible history by event id ascending",
                    200, true, false, 400, 401, 404);
            pagination(history);
            closeRequestSchemas(api);
        };
    }

    private void addSecurityRoutes(OpenAPI api) {
        Operation login = new Operation().tags(List.of("auth")).requestBody(body("application/x-www-form-urlencoded",
                new ObjectSchema().additionalProperties(false)
                        .addProperty("email", new StringSchema().format("email").maxLength(254))
                        .addProperty("password", new StringSchema().format("password")
                                .description("Password uses at most 72 UTF-8 bytes."))
                        .required(List.of("email", "password")), Map.of("email", "visitor@example.invalid")));
        describe(login, "login", "Sign in. Refresh CSRF after the session cookie changes",
                204, false, true, 400, 401, 403, 415);
        login.getResponses().get("204").addHeaderObject("Set-Cookie", new Header().schema(new StringSchema())
                .description("Browser-managed HttpOnly JSESSIONID. Secure on the default and public profiles."));
        api.path(AUTH + "/login", new PathItem().post(login));
        Operation logout = new Operation().tags(List.of("auth"));
        describe(logout, "logout", "Invalidate the current session", 204, true, true, 401, 403);
        api.path(AUTH + "/logout", new PathItem().post(logout));
        var health = new Operation().tags(List.of("infrastructure")).operationId("getHealth")
                .summary("Read aggregate health").responses(new ApiResponses()
                        .addApiResponse("200", healthResponse("UP"))
                        .addApiResponse("503", healthResponse("DOWN")));
        api.path("/actuator/health", new PathItem().get(health));
    }

    private ApiResponse healthResponse(String status) {
        return new ApiResponse().description(status).content(new Content().addMediaType(JSON,
                new MediaType().schema(new ObjectSchema().addProperty("status", new StringSchema().example(status)))));
    }

    private void describe(Operation operation, String id, String summary, int success, boolean session,
            boolean csrf, int... errors) {
        operation.operationId(id).summary(summary);
        SecurityRequirement requirement = new SecurityRequirement();
        if (session) {
            requirement.addList("session");
        }
        if (csrf) {
            requirement.addList("csrf");
        }
        if (!requirement.isEmpty()) {
            operation.addSecurityItem(requirement);
        }
        ApiResponses inferred = operation.getResponses();
        ApiResponse response = inferred == null ? null : inferred.get("200");
        if (response == null && inferred != null) {
            response = inferred.get(Integer.toString(success));
        }
        if (response == null) {
            response = new ApiResponse();
        } else if (response.getContent() != null && response.getContent().containsKey("*/*")) {
            var representation = response.getContent().remove("*/*");
            response.getContent().addMediaType(JSON, representation);
        }
        ApiResponses responses = new ApiResponses().addApiResponse(Integer.toString(success), response.description("Success"));
        for (int status : errors) {
            responses.addApiResponse(Integer.toString(status), problem(status));
        }
        responses.addApiResponse("500", problem(500));
        operation.setResponses(responses);
    }

    private ApiResponse problem(int status) {
        return new ApiResponse().description(ERRORS.get(status)).content(new Content().addMediaType(
                "application/problem+json", new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiProblem"))));
    }

    private RequestBody body(String mediaType, Schema<?> schema, Object example) {
        return new RequestBody().required(true).content(new Content().addMediaType(mediaType,
                new MediaType().schema(schema).example(example)));
    }

    private void pagination(Operation operation) {
        operation.description("Zero-based page. Default size 20, maximum 50. page × size may not exceed 10,000.");
        operation.getParameters().forEach(parameter -> {
            if ("page".equals(parameter.getName()) || "size".equals(parameter.getName())) {
                boolean page = parameter.getName().equals("page");
                IntegerSchema schema = new IntegerSchema();
                schema.setDefault(page ? 0 : 20);
                schema.setMinimum(java.math.BigDecimal.valueOf(page ? 0 : 1));
                if (!page) {
                    schema.setMaximum(java.math.BigDecimal.valueOf(50));
                }
                parameter.schema(schema);
            }
        });
    }

    private void closeRequestSchemas(OpenAPI api) {
        var schemas = api.getComponents().getSchemas();
        for (String name : List.of("RegistrationRequest", "OpenTicketRequest", "TransitionTicketRequest")) {
            schemas.get(name).setAdditionalProperties(false);
        }
        Schema<?> password = (Schema<?>) schemas.get("RegistrationRequest").getProperties().get("password");
        password.description("At least 12 Unicode characters, up to 72 UTF-8 bytes.")
                .minLength(12).format("password");
    }
}

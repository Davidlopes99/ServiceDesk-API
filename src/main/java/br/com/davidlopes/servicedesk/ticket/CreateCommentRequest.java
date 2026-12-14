package br.com.davidlopes.servicedesk.ticket;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;
import tools.jackson.databind.node.ObjectNode;

record CreateCommentRequest(String body) {

    CreateCommentRequest {
        body = body == null ? "" : body.strip();
        if (body.indexOf('\0') >= 0 || body.codePointCount(0, body.length()) > 2000
                || body.codePoints().allMatch(codePoint ->
                        Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint))) {
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
        }
    }

    static CreateCommentRequest from(ObjectNode request) {
        var body = request.get("body");
        if (request.size() != 1 || body == null || !body.isString()) {
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
        }
        return new CreateCommentRequest(body.asText());
    }
}

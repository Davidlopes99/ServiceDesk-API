package br.com.davidlopes.servicedesk.identity;

import jakarta.validation.Valid;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/administration")
class AdministrationController {
    private final AccountDirectory accounts;

    AdministrationController(AccountDirectory accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/technicians")
    ResponseEntity<TechnicianPage> listTechnicians(@AuthenticationPrincipal AccountPrincipal account,
            @Valid @ParameterObject @ModelAttribute(binding = false) TechnicianQuery query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(accounts.listTechnicians(account, query));
    }
}

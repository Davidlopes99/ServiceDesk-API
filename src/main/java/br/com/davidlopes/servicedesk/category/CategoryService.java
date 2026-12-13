package br.com.davidlopes.servicedesk.category;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Service
public class CategoryService {

    private final CategoryRepository categories;

    CategoryService(CategoryRepository categories) {
        this.categories = categories;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return categories.findAllByOrderBySlugAsc();
    }

    @Transactional(readOnly = true)
    public CategoryResponse require(UUID id) {
        return categories.findProjectedById(id)
                .orElseThrow(() -> new ApiProblems.Failure(ApiProblems.Kind.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public Map<UUID, CategoryResponse> summaries(Collection<UUID> ids) {
        return categories.findProjectedByIdIn(ids).stream()
                .collect(Collectors.toMap(CategoryResponse::id, Function.identity()));
    }
}

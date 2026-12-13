package br.com.davidlopes.servicedesk.category;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

interface CategoryRepository extends Repository<Category, UUID> {

    List<CategoryResponse> findAllByOrderBySlugAsc();

    Optional<CategoryResponse> findProjectedById(UUID id);

    List<CategoryResponse> findProjectedByIdIn(Collection<UUID> ids);
}

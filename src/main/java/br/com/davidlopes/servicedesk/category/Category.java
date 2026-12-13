package br.com.davidlopes.servicedesk.category;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "categories")
class Category {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 48)
    private String slug;

    @Column(nullable = false, length = 80)
    private String name;

    protected Category() {
    }
}

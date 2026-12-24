package com.elearning.menu.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * A sidebar item. {@code slugname} is the front-end route; {@code accessName} is the permission
 * needed to see it (null = any role that has the menu assigned).
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "system_modules", uniqueConstraints = {
        @UniqueConstraint(name = "uk_system_modules_slugname", columnNames = "slugname")})
public class SystemModule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "section_module_id", nullable = false)
    private SectionModule sectionModule;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 150)
    private String slugname;

    @Column(nullable = false, length = 50)
    private String icon = "";

    @Column(length = 255)
    private String description;

    @Column(name = "access_name", length = 100)
    private String accessName;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @OneToMany(mappedBy = "module", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<Submodule> children = new ArrayList<>();
}

package com.elearning.menu.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** A sidebar group (e.g. "Teaching"). */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "section_modules")
public class SectionModule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 20)
    private String color = "";

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private boolean status = true;

    @OneToMany(mappedBy = "sectionModule")
    @OrderBy("sortOrder ASC")
    private List<SystemModule> children = new ArrayList<>();
}

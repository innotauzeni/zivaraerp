package com.elearning.planning;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "scheme_weeks")
@Getter
@Setter
public class SchemeWeek {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scheme_id")
    private SchemeOfWork scheme;
    private int weekNo;
    private LocalDate weekEnding;
    @Column(nullable = false)
    private String topic;
    @Column(columnDefinition = "TEXT") private String objectives;
    @Column(columnDefinition = "TEXT") private String competences;
    @Column(columnDefinition = "TEXT") private String content;
    @Column(columnDefinition = "TEXT") private String methods;
    @Column(columnDefinition = "TEXT") private String media;
    @Column(name = "refs", columnDefinition = "TEXT") private String references;
    @Column(columnDefinition = "TEXT") private String evaluation;
    private int sortOrder;
}

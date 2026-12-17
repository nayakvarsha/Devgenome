package com.devgenome.entity;

import jakarta.persistence.*;

@Entity
public class RecruiterAccess {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true, nullable = false) public String login;
    public String company;
    public String status; // PENDING, APPROVED or REJECTED
}

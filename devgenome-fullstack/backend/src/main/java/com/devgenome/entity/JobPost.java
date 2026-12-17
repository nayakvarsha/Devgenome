package com.devgenome.entity;

import jakarta.persistence.*;

@Entity
public class JobPost {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true, nullable = false) public String token;
    public String recruiterLogin;
    public String recruiterEmail;
    public String role;
    @Column(columnDefinition = "text") public String skills;
}

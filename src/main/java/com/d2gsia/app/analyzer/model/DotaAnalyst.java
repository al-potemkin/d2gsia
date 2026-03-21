package com.d2gsia.app.analyzer.model;

import lombok.Data;

import java.util.List;

@Data
public class DotaAnalyst {
    private List<Team> teams;
    private String predictionComment;
    private String memeComment;
}

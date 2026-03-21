package com.d2gsia.app.analyzer.model;

import lombok.Data;

import java.util.List;

@Data
public class Team {
    private String teamSide;
    private List<Player> players;
}

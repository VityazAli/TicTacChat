package com.tictacchat.db;

/** Statistik satu pemain untuk leaderboard. */
public record UserStats(String username, int wins, int losses, int draws) { }

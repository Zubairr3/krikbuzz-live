package com.krikbuzz.live.match.repository;

import org.springframework.data.jpa.repository.JpaRepository;


import com.krikbuzz.live.match.entity.Match;
public interface MatchRepository extends JpaRepository<Match, String> {
}

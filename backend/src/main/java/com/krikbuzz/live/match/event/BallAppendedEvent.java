package com.krikbuzz.live.match.event;


import com.krikbuzz.live.match.dto.MatchDtos.BallDto;


import com.krikbuzz.live.match.dto.MatchDtos;
    public record BallAppendedEvent(BallDto ball) {
    }


package com.krikbuzz.live.ask.service;

import com.krikbuzz.live.ask.dto.AskDtos.AskResponse;
import com.krikbuzz.live.ask.service.QuestionClassifier.Question;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.service.MatchService;
import com.krikbuzz.live.match.entity.Match;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** "Ask the match": classify the question, compute the answer from stored balls, or refuse. */
@Service
public class AskService {

    private final MatchService matches;
    private final BallService balls;
    private final QuestionClassifier classifier;
    private final AnswerComposer composer;

    public AskService(MatchService matches, BallService balls, QuestionClassifier classifier,
                      AnswerComposer composer) {
        this.matches = matches;
        this.balls = balls;
        this.classifier = classifier;
        this.composer = composer;
    }

    public AskResponse ask(String matchId, String question) {
        Match match = matches.require(matchId); // 404 for an unknown match
        Optional<Ball> last = balls.latest(matchId);
        List<Ball> round = last.map(b -> balls.inRound(matchId, b.getRoundNo())).orElse(List.of());
        List<String> batters = round.stream().map(Ball::getBatter).distinct().toList();
        List<String> bowlers = round.stream().map(Ball::getBowler).distinct().toList();
        Question q = classifier.classify(question, batters, bowlers);
        return composer.compose(q, round, match.getTeamA(), match.getTeamB(), match.getMaxOvers());
    }
}
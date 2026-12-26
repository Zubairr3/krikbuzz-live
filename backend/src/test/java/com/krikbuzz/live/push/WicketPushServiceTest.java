package com.krikbuzz.live.push;

import static org.mockito.Mockito.*;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.event.BallAppendedEvent;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.time.Instant;

class WicketPushServiceTest {
    @Test void ignoresNonWicketsAndUnconfiguredVapid(){
        PushSubscriptionRepository repo=mock(PushSubscriptionRepository.class);
        WicketPushService service=new WicketPushService(repo,new ObjectMapper(),"","","mailto:test@example.com");
        BallDto noWicket=new BallDto("ball",1,"demo",1,1,0,1,"0.1","Batter","Bowler",1,0,1,ExtraType.NONE,true,false,null,null,java.time.Instant.now());
        service.onBall(new BallAppendedEvent(noWicket));
        verifyNoInteractions(repo);
    }
    @Test void wicketDispatchesToStoredSubscriptions(){
        PushSubscriptionRepository repo=mock(PushSubscriptionRepository.class);
        when(repo.findAll()).thenReturn(java.util.List.of());
        String pub="BGgL7I82SAQM78oyGwaJdrQFhVfZqL9h4Y18BLtgJQ-9pSGXwxqAWQudqmcv41RcWgk1ssUeItv4-8khxbhYveM=";
        String priv="ANlfcVVFB4JiMYcI74_h9h04QZ1Ks96AyEa1yrMgDwn3";
        WicketPushService service=new WicketPushService(repo,new ObjectMapper(),pub,priv,"mailto:test@example.com");
        BallDto wicket=new BallDto("ball",2,"demo",1,1,0,2,"0.2","Batter","Bowler",0,0,0,ExtraType.NONE,true,true,"bowled",null,Instant.now());
        service.onBall(new BallAppendedEvent(wicket));
        await().atMost(Duration.ofSeconds(3)).untilAsserted(()->verify(repo).findAll());
    }
}

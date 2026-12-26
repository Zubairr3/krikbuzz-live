package com.krikbuzz.live.push;

import com.krikbuzz.live.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController @RequestMapping("/api/push")
public class PushController {
    public record SubscribeRequest(@NotBlank @Size(max=2048) String endpoint,
            @NotBlank @Size(max=256) String p256dh,@NotBlank @Size(max=128) String auth) { }
    public record VapidResponse(String publicKey, boolean configured) { }
    private final PushSubscriptionService subscriptions; private final WicketPushService push;
    public PushController(PushSubscriptionService subscriptions,WicketPushService push){this.subscriptions=subscriptions;this.push=push;}
    @GetMapping("/vapid") public VapidResponse vapid(){
        return new VapidResponse(push.configured() ? push.publicKey() : null, push.configured());
    }
    @PostMapping("/subscriptions") public void subscribe(@Valid @RequestBody SubscribeRequest request,@AuthenticationPrincipal AuthUser user){
        subscriptions.subscribe(user.id(),request.endpoint(),request.p256dh(),request.auth());
    }
    @DeleteMapping("/subscriptions") public void unsubscribe(@Valid @RequestBody SubscribeRequest request,@AuthenticationPrincipal AuthUser user){
        subscriptions.unsubscribe(user.id(),request.endpoint());
    }
}

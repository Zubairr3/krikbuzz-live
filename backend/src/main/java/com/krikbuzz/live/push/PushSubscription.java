package com.krikbuzz.live.push;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name="push_subscriptions", uniqueConstraints=@UniqueConstraint(name="uk_push_endpoint", columnNames="endpoint"))
public class PushSubscription {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private long userId;
    @Column(nullable=false, length=2048) private String endpoint;
    @Column(nullable=false, length=256) private String p256dh;
    @Column(nullable=false, length=128) private String auth;
    protected PushSubscription() { }
    public PushSubscription(long userId,String endpoint,String p256dh,String auth){this.userId=userId;this.endpoint=endpoint;this.p256dh=p256dh;this.auth=auth;}
    public Long getId(){return id;} public long getUserId(){return userId;} public String getEndpoint(){return endpoint;} public String getP256dh(){return p256dh;} public String getAuth(){return auth;}
    public void update(long userId,String p256dh,String auth){this.userId=userId;this.p256dh=p256dh;this.auth=auth;}
}

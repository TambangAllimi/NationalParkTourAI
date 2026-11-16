package com.npjourney.user.entity;

import com.npjourney.common.entity.BaseCreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 게스트 세션과 회원 계정을 함께 담는 공용 앵커. 다른 모든 엔티티가 userId 로 참조한다. */
@Entity
@Table(name = "app_user")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AppUser extends BaseCreatedEntity {

    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "is_guest", nullable = false)
    private boolean guest;

    @Column(name = "login_id")
    private String loginId;

    @Column(name = "password_hash")
    private String passwordHash;

    private AppUser(String userId, boolean guest, String loginId, String passwordHash) {
        this.userId = userId;
        this.guest = guest;
        this.loginId = loginId;
        this.passwordHash = passwordHash;
    }

    public static AppUser createGuest(String userId) {
        return new AppUser(userId, true, null, null);
    }

    public static AppUser createMember(String userId, String loginId, String passwordHash) {
        return new AppUser(userId, false, loginId, passwordHash);
    }

    /** 게스트를 회원으로 승격한다. user_id 가 유지되므로 기존 Journey 가 그대로 이어진다. */
    public void upgradeToMember(String loginId, String passwordHash) {
        this.guest = false;
        this.loginId = loginId;
        this.passwordHash = passwordHash;
    }
}

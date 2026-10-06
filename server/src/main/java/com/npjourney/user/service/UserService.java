package com.npjourney.user.service;

import com.npjourney.auth.security.JwtTokenProvider;
import com.npjourney.user.dto.GuestSessionResponseDto;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final AppUserRepository appUserRepository;
    private final JwtTokenProvider jwtTokenProvider;

    /** USR-01: 게스트를 저장하고 게스트 토큰을 발급한다. 호출마다 새 사용자를 만든다. */
    @Transactional
    public GuestSessionResponseDto createGuest() {
        AppUser guest = appUserRepository.save(AppUser.createGuest(UUID.randomUUID().toString()));
        return GuestSessionResponseDto.of(guest, jwtTokenProvider.issue(guest.getUserId(), true));
    }
}

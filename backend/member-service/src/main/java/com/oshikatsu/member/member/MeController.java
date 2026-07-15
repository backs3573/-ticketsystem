package com.oshikatsu.member.member;

import com.oshikatsu.component.Constants;
import com.oshikatsu.member.member.dto.MeResponse;
import com.oshikatsu.member.member.dto.UpdateMeRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me")
public class MeController {
  private final MemberProfileRepository profiles;

  public MeController(MemberProfileRepository profiles) {
    this.profiles = profiles;
  }

  @GetMapping
  public MeResponse me(Authentication auth) {
    var userId = (String) auth.getPrincipal();
    var profile = profiles.findByUserId(userId)
        .orElseGet(() -> profiles.save(new MemberProfile(userId, Constants.DEFAULT_DISPLAY_NAME, null)));

    return toResponse(profile);
  }

  @PutMapping
  public MeResponse updateMe(@RequestBody @Valid UpdateMeRequest req, Authentication auth) {
    var userId = (String) auth.getPrincipal();
    var profile = profiles.findByUserId(userId)
        .orElseGet(() -> new MemberProfile(userId, req.nickname(), req.favoriteMemberName()));

    profile.setNickname(req.nickname());
    profile.setFavoriteMemberName(req.favoriteMemberName());
    profile.setBio(req.bio());
    profile.setProfileImageUrl(req.profileImageUrl());
    profiles.save(profile);

    return toResponse(profile);
  }

  private MeResponse toResponse(MemberProfile profile) {
    return new MeResponse(
        profile.getUserId(),
        profile.getNickname(),
        profile.getFavoriteMemberName(),
        profile.getBio(),
        profile.getProfileImageUrl(),
        profile.getFanLevel(),
        profile.getTotalSpentAmount(),
        profile.getTicketCount(),
        profile.getCreatedAt(),
        profile.getUpdatedAt()
    );
  }
}


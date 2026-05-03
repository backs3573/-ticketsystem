package com.oshikatsu.member.member;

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
        .orElseGet(() -> profiles.save(new MemberProfile(userId, "推し活ユーザー", null)));

    return new MeResponse(
        profile.getUserId(),
        profile.getDisplayName(),
        profile.getFavoriteArtist(),
        profile.getCreatedAt()
    );
  }

  @PutMapping
  public MeResponse updateMe(@RequestBody @Valid UpdateMeRequest req, Authentication auth) {
    var userId = (String) auth.getPrincipal();
    var profile = profiles.findByUserId(userId)
        .orElseGet(() -> profiles.save(new MemberProfile(userId, req.displayName(), req.favoriteArtist())));

    profile.setDisplayName(req.displayName());
    profile.setFavoriteArtist(req.favoriteArtist());
    profiles.save(profile);

    return new MeResponse(
        profile.getUserId(),
        profile.getDisplayName(),
        profile.getFavoriteArtist(),
        profile.getCreatedAt()
    );
  }
}


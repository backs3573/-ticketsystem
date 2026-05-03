package com.oshikatsu.member.member;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberProfileRepository extends JpaRepository<MemberProfile, Long> {
  Optional<MemberProfile> findByUserId(String userId);
}


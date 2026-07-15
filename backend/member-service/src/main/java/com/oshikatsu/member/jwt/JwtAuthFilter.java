package com.oshikatsu.member.jwt;

import com.oshikatsu.component.Constants;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {
  private final JwtVerifier verifier;

  public JwtAuthFilter(JwtVerifier verifier) {
    this.verifier = verifier;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request,
      HttpServletResponse response,
      FilterChain filterChain
  ) throws ServletException, IOException {
    var header = request.getHeader("Authorization");
    if (header == null || !header.startsWith("Bearer ")) {
      filterChain.doFilter(request, response);
      return;
    }

    var token = header.substring("Bearer ".length()).trim();
    try {
      Claims claims = verifier.verifyAndGetClaims(token);
      var userId = claims.getSubject();
      var roles = claims.get(Constants.JWT_CLAIM_ROLES, String.class);
      // roles はカンマ区切りの文字列（例: "ROLE_USER,ROLE_ADMIN"）
      var authorities = roles == null || roles.isBlank()
          ? List.<SimpleGrantedAuthority>of()
          : Arrays.stream(roles.split(","))
              .map(String::trim)
              .filter(r -> !r.isEmpty())
              .map(SimpleGrantedAuthority::new)
              .toList();

      var auth = new UsernamePasswordAuthenticationToken(userId, null, authorities);
      auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
      SecurityContextHolder.getContext().setAuthentication(auth);
    } catch (Exception e) {
      SecurityContextHolder.clearContext();
    }

    filterChain.doFilter(request, response);
  }
}


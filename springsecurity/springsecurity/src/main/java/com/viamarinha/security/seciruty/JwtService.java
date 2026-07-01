package com.viamarinha.security.seciruty;

import com.viamarinha.security.dto.JwtAuthenticationDto;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

@Component
public class JwtService {

    @Value("1NfNX8buFwfX7Pxq32lULCM8DEp5efyDs8wyIxcI2euIHG9o_3JdgKE-lWSk0m1IDjlRa1sOA1ljZtQ_Co6Olw")
    private String jwtSecret;

    public JwtAuthenticationDto generateAuthToken(String eamil) {
        JwtAuthenticationDto jwtAuthenticationDto = new JwtAuthenticationDto();
        jwtAuthenticationDto.setToken(generateNewToken(eamil));
        jwtAuthenticationDto.setRefreshToken(eamil);
        return jwtAuthenticationDto;
    }

    public JwtAuthenticationDto refreshBaseToken(String eamil, String refreshToken) {
        JwtAuthenticationDto jwtAuthenticationDto = new JwtAuthenticationDto();
        jwtAuthenticationDto.setToken(generateNewToken(eamil));
        jwtAuthenticationDto.setRefreshToken(refreshToken);
        return jwtAuthenticationDto;
    }

    public String getEamilFromToken(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(getSignInKey())
                .build()
                .parseClaimsJws(token)
                .getBody()
                .getSubject();

    }

    private String generateNewToken(String email) {
        Date date = Date.from(LocalDateTime.now().plusMinutes(1).atZone(ZoneId.systemDefault()).toInstant());
        return Jwts
                .builder()
                .setSubject(email)
                .setExpiration(date)
                .signWith(getSignInKey()).compact();
    }

    private String jenerateRefreshJwtTkenn(String email) {
        Date date = Date.from(LocalDateTime.now().plusDays(1).atZone(ZoneId.systemDefault()).toInstant());
        return Jwts
                .builder()
                .setSubject(email)
                .setExpiration(date)
                .signWith(getSignInKey()).compact();
    }

    private SecretKey getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}

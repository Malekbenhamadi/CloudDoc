package com.clouddoc.identity.config;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

@Configuration
public class JwtConfiguration {

    @Bean
    RSAKey jwtRsaKey(
            @Value("${security.jwt.private-key}") String privateKeyBase64,
            @Value("${security.jwt.public-key}") String publicKeyBase64,
            @Value("${security.jwt.key-id}") String keyId
    ) {
        try {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            var privateKey = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(
                    Base64.getDecoder().decode(privateKeyBase64.getBytes(StandardCharsets.US_ASCII))));
            var publicKey = keyFactory.generatePublic(new X509EncodedKeySpec(
                    Base64.getDecoder().decode(publicKeyBase64.getBytes(StandardCharsets.US_ASCII))));

            if (!(privateKey instanceof RSAPrivateCrtKey rsaPrivateKey)
                    || !(publicKey instanceof RSAPublicKey rsaPublicKey)
                    || !rsaPrivateKey.getModulus().equals(rsaPublicKey.getModulus())
                    || !rsaPrivateKey.getPublicExponent().equals(rsaPublicKey.getPublicExponent())
                    || rsaPublicKey.getModulus().bitLength() < 2048) {
                throw new IllegalStateException("JWT RSA keys must match and be at least 2048 bits");
            }

            return new RSAKey.Builder(rsaPublicKey)
                    .privateKey(rsaPrivateKey)
                    .keyID(keyId)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyUse(KeyUse.SIGNATURE)
                    .build();
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to load JWT RSA keys from configuration", exception);
        }
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey jwtRsaKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwtRsaKey)));
    }

    @Bean
    JwtDecoder jwtDecoder(
            RSAKey jwtRsaKey,
            @Value("${security.jwt.issuer}") String issuer
    ) throws JOSEException {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(jwtRsaKey.toRSAPublicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    @Bean
    JWKSet jwkSet(RSAKey jwtRsaKey) {
        return new JWKSet(jwtRsaKey.toPublicJWK());
    }
}

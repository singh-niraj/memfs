package com.memfs.unit;

import com.memfs.application.service.PermissionService;
import com.memfs.domain.entity.FileSystemNode;
import com.memfs.domain.enums.NodeType;
import com.memfs.infrastructure.exception.Exceptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@DisplayName("PermissionService")
class PermissionServiceTest {

    private PermissionService service;

    @BeforeEach
    void setUp() {
        service = new PermissionService();
    }

    @Test
    @DisplayName("owner with write bit can write")
    void owner_withWriteBit_canWrite() {
        setAuth("alice", "ROLE_USER");
        FileSystemNode node = buildFile("alice", (short) 6, (short) 4, (short) 4); // rw-r--r--

        assertThat(service.canWrite(node)).isTrue();
    }

    @Test
    @DisplayName("other user without write bit cannot write")
    void other_withoutWriteBit_cannotWrite() {
        setAuth("bob", "ROLE_USER");
        FileSystemNode node = buildFile("alice", (short) 6, (short) 4, (short) 4); // rw-r--r--

        assertThat(service.canWrite(node)).isFalse();
    }

    @Test
    @DisplayName("admin can write regardless of permission bits")
    void admin_canAlwaysWrite() {
        setAuth("admin", "ROLE_ADMIN");
        FileSystemNode node = buildFile("alice", (short) 0, (short) 0, (short) 0); // ---------

        assertThat(service.canWrite(node)).isTrue();
    }

    @Test
    @DisplayName("requireWrite throws for unpermitted caller")
    void requireWrite_throwsForUnpermitted() {
        setAuth("bob", "ROLE_USER");
        FileSystemNode node = buildFile("alice", (short) 6, (short) 4, (short) 4);

        assertThatThrownBy(() -> service.requireWrite(node))
                .isInstanceOf(Exceptions.PermissionDeniedException.class)
                .hasMessageContaining("lacks write permission");
    }

    @Test
    @DisplayName("toNotation converts bits correctly")
    void toNotation_correctFormat() {
        assertThat(PermissionService.toNotation((short) 7, (short) 5, (short) 4))
                .isEqualTo("rwxr-xr--");
        assertThat(PermissionService.toNotation((short) 6, (short) 4, (short) 4))
                .isEqualTo("rw-r--r--");
        assertThat(PermissionService.toNotation((short) 0, (short) 0, (short) 0))
                .isEqualTo("---------");
    }

    private void setAuth(String username, String... roles) {
        var authorities = java.util.Arrays.stream(roles)
                .map(SimpleGrantedAuthority::new)
                .toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, authorities));
    }

    private FileSystemNode buildFile(String owner, short ownerBits, short groupBits, short otherBits) {
        return FileSystemNode.builder()
                .id(UUID.randomUUID())
                .name("test.txt")
                .absolutePath("/test.txt")
                .nodeType(NodeType.FILE)
                .owner(owner)
                .groupName("users")
                .ownerBits(ownerBits)
                .groupBits(groupBits)
                .otherBits(otherBits)
                .createdAt(Instant.now())
                .modifiedAt(Instant.now())
                .accessedAt(Instant.now())
                .build();
    }
}

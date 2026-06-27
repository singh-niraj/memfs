package com.memfs.unit;

import com.memfs.infrastructure.config.PathUtils;
import com.memfs.infrastructure.exception.Exceptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;

@DisplayName("PathUtils")
class PathUtilsTest {

    @Test
    void validate_acceptsValidAbsolutePaths() {
        assertThatNoException().isThrownBy(() -> PathUtils.validate("/"));
        assertThatNoException().isThrownBy(() -> PathUtils.validate("/home/alice/notes.txt"));
        assertThatNoException().isThrownBy(() -> PathUtils.validate("/a/b/c/d/e"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "relative/path", "/home/../etc/passwd", "/home/\0null"})
    @DisplayName("rejects invalid paths")
    void validate_rejectsInvalidPaths(String path) {
        assertThatThrownBy(() -> PathUtils.validate(path))
                .isInstanceOf(Exceptions.InvalidPathException.class);
    }

    @Test
    void parentPath_returnsParent() {
        assertThat(PathUtils.parentPath("/home/alice/notes.txt")).isEqualTo("/home/alice");
        assertThat(PathUtils.parentPath("/home/alice")).isEqualTo("/home");
        assertThat(PathUtils.parentPath("/home")).isEqualTo("/");
        assertThat(PathUtils.parentPath("/")).isEqualTo("/");
    }

    @Test
    void fileName_returnsLastComponent() {
        assertThat(PathUtils.fileName("/home/alice/notes.txt")).isEqualTo("notes.txt");
        assertThat(PathUtils.fileName("/home")).isEqualTo("home");
        assertThat(PathUtils.fileName("/")).isEqualTo("/");
    }

    @Test
    void join_buildsCorrectPath() {
        assertThat(PathUtils.join("/home/alice", "notes.txt")).isEqualTo("/home/alice/notes.txt");
        assertThat(PathUtils.join("/", "home")).isEqualTo("/home");
    }

    @Test
    void normalize_fixesDoubleSlashes() {
        assertThat(PathUtils.normalize("/home//alice///notes.txt")).isEqualTo("/home/alice/notes.txt");
        assertThat(PathUtils.normalize("/home/alice/")).isEqualTo("/home/alice");
        assertThat(PathUtils.normalize("/")).isEqualTo("/");
    }

    @Test
    void validateName_acceptsValidNames() {
        assertThatNoException().isThrownBy(() -> PathUtils.validateName("notes.txt"));
        assertThatNoException().isThrownBy(() -> PathUtils.validateName(".hidden"));
        assertThatNoException().isThrownBy(() -> PathUtils.validateName("file name with spaces"));
    }

    @Test
    void validateName_rejectsNamesWithSlash() {
        assertThatThrownBy(() -> PathUtils.validateName("bad/name"))
                .isInstanceOf(Exceptions.ValidationException.class);
    }

    @Test
    void validateName_rejectsBlankName() {
        assertThatThrownBy(() -> PathUtils.validateName(""))
                .isInstanceOf(Exceptions.ValidationException.class);
    }
}

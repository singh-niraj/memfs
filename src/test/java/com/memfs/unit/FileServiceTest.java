package com.memfs.unit;

import com.memfs.api.dto.request.CreateFileRequest;
import com.memfs.api.dto.request.WriteFileRequest;
import com.memfs.api.dto.response.NodeResponse;
import com.memfs.application.service.*;
import com.memfs.domain.entity.FileContent;
import com.memfs.domain.entity.FileSystemNode;
import com.memfs.domain.entity.FileVersion;
import com.memfs.domain.enums.NodeType;
import com.memfs.domain.repository.FileContentRepository;
import com.memfs.domain.repository.FileSystemNodeRepository;
import com.memfs.domain.repository.FileVersionRepository;
import com.memfs.domain.repository.QuotaUsageRepository;
import com.memfs.infrastructure.config.ChecksumCalculator;
import com.memfs.infrastructure.config.FileSystemProperties;
import com.memfs.infrastructure.exception.Exceptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link FileService}.
 * All dependencies are mocked — no database or Redis required.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileService")
class FileServiceTest {

    @Mock FileSystemNodeRepository nodeRepo;
    @Mock FileContentRepository contentRepo;
    @Mock FileVersionRepository versionRepo;
    @Mock QuotaUsageRepository quotaRepo;
    @Mock PermissionService permissionService;
    @Mock QuotaService quotaService;
    @Mock LockService lockService;
    @Mock ChecksumCalculator checksumCalc;
    @Mock FileSystemProperties props;
    @Mock NodeResponseMapper mapper;

    @InjectMocks
    FileService fileService;

    private FileSystemNode rootDir;
    private FileSystemNode parentDir;
    private FileSystemNode existingFile;

    @BeforeEach
    void setUp() {
        rootDir = buildDir("/", "/", null);
        parentDir = buildDir("home", "/home", rootDir);
        existingFile = buildFile("notes.txt", "/home/notes.txt", parentDir);

        when(props.getMaxFileSizeBytes()).thenReturn(100 * 1024 * 1024L);
        when(props.getMaxVersionsPerFile()).thenReturn(10);
        when(checksumCalc.compute(any())).thenReturn("abc123");
        when(permissionService.currentUser()).thenReturn("alice");
        when(mapper.toNodeResponse(any(), anyInt(), anyBoolean()))
                .thenAnswer(inv -> mockNodeResponse((FileSystemNode) inv.getArgument(0)));
    }

    @Nested
    @DisplayName("createFile")
    class CreateFile {

        @Test
        @DisplayName("creates file when parent exists and caller has write permission")
        void createFile_happyPath_returnsNodeResponse() {
            String path = "/home/new.txt";
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home")).thenReturn(Optional.of(parentDir));
            when(nodeRepo.existsByAbsolutePathAndDeletedFalse(path)).thenReturn(false);
            when(nodeRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(contentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            CreateFileRequest req = new CreateFileRequest(path,
                    Base64.getEncoder().encodeToString("hello".getBytes()),
                    "alice", "users", Map.of());

            NodeResponse result = fileService.createFile(req);

            assertThat(result).isNotNull();
            verify(quotaService).reserveAndCommit(eq("alice"), eq(5L));
            verify(nodeRepo).save(any(FileSystemNode.class));
            verify(contentRepo).save(any(FileContent.class));
        }

        @Test
        @DisplayName("throws PathAlreadyExistsException when path is taken")
        void createFile_whenPathExists_throwsConflict() {
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home")).thenReturn(Optional.of(parentDir));
            when(nodeRepo.existsByAbsolutePathAndDeletedFalse("/home/notes.txt")).thenReturn(true);

            CreateFileRequest req = new CreateFileRequest("/home/notes.txt", null,
                    null, null, Map.of());

            assertThatThrownBy(() -> fileService.createFile(req))
                    .isInstanceOf(Exceptions.PathAlreadyExistsException.class);
        }

        @Test
        @DisplayName("throws DirectoryNotFoundException when parent does not exist")
        void createFile_whenParentMissing_throwsNotFound() {
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/missing")).thenReturn(Optional.empty());

            CreateFileRequest req = new CreateFileRequest("/missing/file.txt", null,
                    null, null, Map.of());

            assertThatThrownBy(() -> fileService.createFile(req))
                    .isInstanceOf(Exceptions.DirectoryNotFoundException.class);
        }

        @Test
        @DisplayName("throws ValidationException when content exceeds max file size")
        void createFile_whenContentTooLarge_throwsValidation() {
            when(props.getMaxFileSizeBytes()).thenReturn(10L);
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home")).thenReturn(Optional.of(parentDir));
            when(nodeRepo.existsByAbsolutePathAndDeletedFalse(anyString())).thenReturn(false);

            // 20 bytes — exceeds 10-byte limit
            byte[] big = new byte[20];
            CreateFileRequest req = new CreateFileRequest("/home/big.txt",
                    Base64.getEncoder().encodeToString(big), null, null, Map.of());

            assertThatThrownBy(() -> fileService.createFile(req))
                    .isInstanceOf(Exceptions.ValidationException.class)
                    .hasMessageContaining("exceeds maximum");
        }

        @Test
        @DisplayName("throws InvalidPathException for relative path")
        void createFile_withRelativePath_throwsInvalidPath() {
            CreateFileRequest req = new CreateFileRequest("relative/path.txt", null,
                    null, null, Map.of());

            assertThatThrownBy(() -> fileService.createFile(req))
                    .isInstanceOf(Exceptions.InvalidPathException.class);
        }

        @Test
        @DisplayName("throws InvalidPathException for path traversal")
        void createFile_withPathTraversal_throwsInvalidPath() {
            CreateFileRequest req = new CreateFileRequest("/home/../etc/passwd", null,
                    null, null, Map.of());

            assertThatThrownBy(() -> fileService.createFile(req))
                    .isInstanceOf(Exceptions.InvalidPathException.class);
        }
    }

    @Nested
    @DisplayName("writeFile")
    class WriteFile {

        @Test
        @DisplayName("overwrites content and creates a version entry")
        void writeFile_happyPath_updatesContent() {
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home/notes.txt"))
                    .thenReturn(Optional.of(existingFile));
            FileContent fc = FileContent.builder().node(existingFile)
                    .content("old".getBytes()).build();
            when(contentRepo.findByNodeId(existingFile.getId())).thenReturn(Optional.of(fc));
            when(versionRepo.countByNodeId(existingFile.getId())).thenReturn(0L);
            when(versionRepo.findMaxVersionNumber(existingFile.getId())).thenReturn(Optional.empty());
            when(versionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(nodeRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(contentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(lockService.isLocked(anyString())).thenReturn(false);

            WriteFileRequest req = new WriteFileRequest(
                    Base64.getEncoder().encodeToString("new content".getBytes()));

            NodeResponse result = fileService.writeFile("/home/notes.txt", req);

            assertThat(result).isNotNull();
            verify(versionRepo).save(any(FileVersion.class));
            verify(contentRepo).save(any(FileContent.class));
        }

        @Test
        @DisplayName("throws FileLockedException when locked by another user")
        void writeFile_whenLockedByOther_throwsLocked() {
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home/notes.txt"))
                    .thenReturn(Optional.of(existingFile));
            doThrow(new Exceptions.FileLockedException("/home/notes.txt", "bob"))
                    .when(lockService).assertNotLockedByOther(anyString(), anyString());

            WriteFileRequest req = new WriteFileRequest(
                    Base64.getEncoder().encodeToString("new".getBytes()));

            assertThatThrownBy(() -> fileService.writeFile("/home/notes.txt", req))
                    .isInstanceOf(Exceptions.FileLockedException.class);
        }
    }

    @Nested
    @DisplayName("deleteFile")
    class DeleteFile {

        @Test
        @DisplayName("soft delete marks node as deleted")
        void deleteFile_softDelete_marksDeleted() {
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home/notes.txt"))
                    .thenReturn(Optional.of(existingFile));
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home"))
                    .thenReturn(Optional.of(parentDir));
            when(nodeRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            fileService.deleteFile("/home/notes.txt", false);

            assertThat(existingFile.isDeleted()).isTrue();
            assertThat(existingFile.getDeletedAt()).isNotNull();
            verify(nodeRepo, never()).delete(any());
        }

        @Test
        @DisplayName("hard delete removes node and content")
        void deleteFile_hardDelete_removesNode() {
            FileContent fc = FileContent.builder().node(existingFile)
                    .content("data".getBytes()).build();
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home/notes.txt"))
                    .thenReturn(Optional.of(existingFile));
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home"))
                    .thenReturn(Optional.of(parentDir));
            when(contentRepo.findByNodeId(existingFile.getId())).thenReturn(Optional.of(fc));
            when(versionRepo.findByNodeIdOrderByVersionNumberDesc(existingFile.getId()))
                    .thenReturn(List.of());

            fileService.deleteFile("/home/notes.txt", true);

            verify(contentRepo).delete(fc);
            verify(nodeRepo).delete(existingFile);
        }
    }

    @Nested
    @DisplayName("moveFile")
    class MoveFile {

        @Test
        @DisplayName("updates path and parent without copying content")
        void moveFile_happyPath_updatesPath() {
            FileSystemNode dstParent = buildDir("docs", "/docs", rootDir);

            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home/notes.txt"))
                    .thenReturn(Optional.of(existingFile));
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/home"))
                    .thenReturn(Optional.of(parentDir));
            when(nodeRepo.findByAbsolutePathAndDeletedFalse("/docs"))
                    .thenReturn(Optional.of(dstParent));
            when(nodeRepo.existsByAbsolutePathAndDeletedFalse("/docs/notes.txt")).thenReturn(false);
            when(nodeRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(versionRepo.countByNodeId(any())).thenReturn(0L);
            when(lockService.isLocked(anyString())).thenReturn(false);

            NodeResponse result = fileService.moveFile("/home/notes.txt", "/docs/notes.txt");

            assertThat(result).isNotNull();
            assertThat(existingFile.getAbsolutePath()).isEqualTo("/docs/notes.txt");
            assertThat(existingFile.getParent()).isEqualTo(dstParent);
        }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private FileSystemNode buildDir(String name, String path, FileSystemNode parent) {
        return FileSystemNode.builder()
                .id(UUID.randomUUID())
                .name(name)
                .absolutePath(path)
                .nodeType(NodeType.DIRECTORY)
                .parent(parent)
                .owner("root")
                .groupName("root")
                .ownerBits((short) 7)
                .groupBits((short) 5)
                .otherBits((short) 5)
                .createdAt(Instant.now())
                .modifiedAt(Instant.now())
                .accessedAt(Instant.now())
                .build();
    }

    private FileSystemNode buildFile(String name, String path, FileSystemNode parent) {
        return FileSystemNode.builder()
                .id(UUID.randomUUID())
                .name(name)
                .absolutePath(path)
                .nodeType(NodeType.FILE)
                .parent(parent)
                .owner("alice")
                .groupName("users")
                .ownerBits((short) 6)
                .groupBits((short) 4)
                .otherBits((short) 4)
                .sizeBytes(100)
                .checksum("abc123")
                .createdAt(Instant.now())
                .modifiedAt(Instant.now())
                .accessedAt(Instant.now())
                .build();
    }

    private NodeResponse mockNodeResponse(FileSystemNode node) {
        return new NodeResponse(node.getId(), node.getName(), node.getAbsolutePath(),
                node.getNodeType(), node.getOwner(), node.getGroupName(), "rw-r--r--",
                node.getSizeBytes(), node.getChecksum(), node.isHidden(),
                node.getExtension(), node.getCreatedAt(), node.getModifiedAt(),
                node.getAccessedAt(), Map.of(), 0, false);
    }
}

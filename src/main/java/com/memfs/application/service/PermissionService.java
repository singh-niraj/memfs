package com.memfs.application.service;

import com.memfs.domain.entity.FileSystemNode;
import com.memfs.infrastructure.exception.Exceptions;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Enforces Unix-style 9-bit permission checks on filesystem nodes.
 *
 * <p>Bit layout per class: READ=4 (r--), WRITE=2 (-w-), EXECUTE=1 (--x).
 * Owner bits apply when caller == node.owner; group bits when caller's group == node.groupName.
 */
@Service
public class PermissionService {

    private static final int READ_BIT    = 4;
    private static final int WRITE_BIT   = 2;
    private static final int EXECUTE_BIT = 1;

    /** Returns the current authenticated username from Spring Security. */
    public String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "anonymous";
    }

    /** Returns {@code true} if the current user has the ADMIN role. */
    public boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }

    /**
     * Asserts the current user has READ permission on the given node.
     *
     * @throws Exceptions.PermissionDeniedException if permission is missing
     */
    public void requireRead(FileSystemNode node) {
        if (!canRead(node)) {
            throw new Exceptions.PermissionDeniedException(node.getAbsolutePath(),
                    "caller '" + currentUser() + "' lacks read permission");
        }
    }

    /**
     * Asserts the current user has WRITE permission on the given node.
     *
     * @throws Exceptions.PermissionDeniedException if permission is missing
     */
    public void requireWrite(FileSystemNode node) {
        if (!canWrite(node)) {
            throw new Exceptions.PermissionDeniedException(node.getAbsolutePath(),
                    "caller '" + currentUser() + "' lacks write permission");
        }
    }

    /**
     * Asserts the current user has EXECUTE permission on the given node.
     * EXECUTE on a directory means the ability to list or traverse into it.
     */
    public void requireExecute(FileSystemNode node) {
        if (!canExecute(node)) {
            throw new Exceptions.PermissionDeniedException(node.getAbsolutePath(),
                    "caller '" + currentUser() + "' lacks execute permission");
        }
    }

    public boolean canRead(FileSystemNode node) {
        return isAdmin() || checkBit(node, READ_BIT);
    }

    public boolean canWrite(FileSystemNode node) {
        return isAdmin() || checkBit(node, WRITE_BIT);
    }

    public boolean canExecute(FileSystemNode node) {
        return isAdmin() || checkBit(node, EXECUTE_BIT);
    }

    private boolean checkBit(FileSystemNode node, int bit) {
        String caller = currentUser();
        if (caller.equals(node.getOwner())) {
            return (node.getOwnerBits() & bit) != 0;
        }
        // Group check — simplified: group name equality
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean sameGroup = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + node.getGroupName().toUpperCase()));
        if (sameGroup) {
            return (node.getGroupBits() & bit) != 0;
        }
        return (node.getOtherBits() & bit) != 0;
    }

    /**
     * Converts the three permission bit fields to a 9-character notation (e.g., {@code rwxr-xr-x}).
     */
    public static String toNotation(short ownerBits, short groupBits, short otherBits) {
        return bitsToString(ownerBits) + bitsToString(groupBits) + bitsToString(otherBits);
    }

    private static String bitsToString(short bits) {
        return "" + ((bits & 4) != 0 ? 'r' : '-')
                   + ((bits & 2) != 0 ? 'w' : '-')
                   + ((bits & 1) != 0 ? 'x' : '-');
    }
}

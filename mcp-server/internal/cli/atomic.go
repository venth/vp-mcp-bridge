package cli

import (
	"io"
	"os"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/fsutil"
)

// AtomicWriteFile writes data produced by writeFn into a temporary file in the same
// directory as destPath, syncs and closes it, and atomically renames it into place.
// This avoids corrupting a JAR currently mapped by a running Visual Paradigm JVM.
func AtomicWriteFile(destPath string, mode os.FileMode, writeFn func(io.Writer) error) error {
	return fsutil.AtomicWriteFile(destPath, mode, writeFn)
}

// AtomicCopyFile copies srcPath to destPath atomically via a temp file in destPath's directory.
func AtomicCopyFile(srcPath, destPath string, mode os.FileMode) error {
	return fsutil.AtomicCopyFile(srcPath, destPath, mode)
}

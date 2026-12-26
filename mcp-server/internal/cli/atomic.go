package cli

import (
	"fmt"
	"io"
	"os"
	"path/filepath"
)

// AtomicWriteFile writes data produced by writeFn into a temporary file in the same
// directory as destPath, syncs and closes it, and atomically renames it into place.
// This avoids corrupting a JAR currently mapped by a running Visual Paradigm JVM.
func AtomicWriteFile(destPath string, mode os.FileMode, writeFn func(io.Writer) error) error {
	dir := filepath.Dir(destPath)
	base := filepath.Base(destPath)
	tmp, err := os.CreateTemp(dir, "."+base+".*.tmp")
	if err != nil {
		return fmt.Errorf("create temp file for %s: %w", destPath, err)
	}
	tmpPath := tmp.Name()
	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()

	if err := writeFn(tmp); err != nil {
		_ = tmp.Close()
		return fmt.Errorf("write temp file for %s: %w", destPath, err)
	}
	if err := tmp.Chmod(mode); err != nil {
		_ = tmp.Close()
		return fmt.Errorf("chmod temp file for %s: %w", destPath, err)
	}
	if err := tmp.Sync(); err != nil {
		_ = tmp.Close()
		return fmt.Errorf("sync temp file for %s: %w", destPath, err)
	}
	if err := tmp.Close(); err != nil {
		return fmt.Errorf("close temp file for %s: %w", destPath, err)
	}
	if err := os.Rename(tmpPath, destPath); err != nil {
		return fmt.Errorf("rename temp file to %s: %w", destPath, err)
	}
	cleanup = false
	return nil
}

// AtomicCopyFile copies srcPath to destPath atomically via a temp file in destPath's directory.
func AtomicCopyFile(srcPath, destPath string, mode os.FileMode) error {
	src, err := os.Open(srcPath)
	if err != nil {
		return fmt.Errorf("open source file %s: %w", srcPath, err)
	}
	defer src.Close()

	return AtomicWriteFile(destPath, mode, func(w io.Writer) error {
		_, err := io.Copy(w, src)
		return err
	})
}

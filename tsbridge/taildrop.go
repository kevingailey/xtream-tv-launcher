package tsbridge

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
	"time"
)

const maxTaildropReceiveBytes = 250 * 1024 * 1024

type TaildropFileDto struct {
	Name string `json:"name"`
	Size int64  `json:"size"`
}

// ListTaildropFilesJson returns waiting Taildrop files as a JSON array of {name, size}.
func (b *Bridge) ListTaildropFilesJson() string {
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return "[]"
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	files, err := lc.WaitingFiles(ctx)
	if err != nil || len(files) == 0 {
		return "[]"
	}
	out := make([]TaildropFileDto, 0, len(files))
	for _, f := range files {
		clean, ok := sanitizeTaildropName(f.Name)
		if !ok {
			continue
		}
		out = append(out, TaildropFileDto{Name: clean, Size: f.Size})
	}
	if len(out) == 0 {
		return "[]"
	}
	data, err := json.Marshal(out)
	if err != nil {
		return "[]"
	}
	return string(data)
}

// ReceiveTaildropFile saves a waiting Taildrop file atomically to destDir and removes it from the queue.
func (b *Bridge) ReceiveTaildropFile(baseName string, destDir string) (string, error) {
	cleanName, ok := sanitizeTaildropName(baseName)
	if !ok {
		return "", fmt.Errorf("invalid Taildrop filename: %q", baseName)
	}
	if strings.TrimSpace(destDir) == "" {
		return "", errors.New("destDir cannot be empty")
	}
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return "", errors.New("embedded Tailscale server is not started")
	}
	if err := os.MkdirAll(destDir, 0o700); err != nil {
		return "", fmt.Errorf("create destDir: %w", err)
	}

	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Minute)
	defer cancel()

	rc, _, err := lc.GetWaitingFile(ctx, cleanName)
	if err != nil {
		return "", fmt.Errorf("get waiting file: %w", err)
	}
	defer rc.Close()

	finalPath := filepath.Join(destDir, cleanName)
	tmpPath := finalPath + ".tmp"
	f, err := os.OpenFile(tmpPath, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o600)
	if err != nil {
		return "", fmt.Errorf("create temp file: %w", err)
	}

	written, copyErr := io.Copy(f, io.LimitReader(rc, maxTaildropReceiveBytes+1))
	closeErr := f.Close()
	if copyErr != nil || closeErr != nil {
		_ = os.Remove(tmpPath)
		if copyErr != nil {
			return "", fmt.Errorf("write Taildrop file: %w", copyErr)
		}
		return "", fmt.Errorf("close Taildrop file: %w", closeErr)
	}
	if written > maxTaildropReceiveBytes {
		_ = os.Remove(tmpPath)
		return "", errors.New("Taildrop file exceeds 250 MB limit")
	}
	if err := os.Rename(tmpPath, finalPath); err != nil {
		_ = os.Remove(tmpPath)
		return "", fmt.Errorf("finalize Taildrop file: %w", err)
	}
	_ = lc.DeleteWaitingFile(ctx, cleanName)
	return finalPath, nil
}

// DeleteTaildropFile removes a waiting Taildrop file without saving it.
func (b *Bridge) DeleteTaildropFile(baseName string) error {
	cleanName, ok := sanitizeTaildropName(baseName)
	if !ok {
		return fmt.Errorf("invalid Taildrop filename: %q", baseName)
	}
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return errors.New("embedded Tailscale server is not started")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	return lc.DeleteWaitingFile(ctx, cleanName)
}

func sanitizeTaildropName(raw string) (string, bool) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" || trimmed == "." || trimmed == ".." {
		return "", false
	}
	if strings.ContainsAny(trimmed, `/\`) {
		return "", false
	}
	base := filepath.Base(trimmed)
	if base != trimmed || base == "." || base == ".." {
		return "", false
	}
	return base, true
}

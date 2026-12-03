package com.pawmento.media.application.port.out;

public interface LockMediaForDeletionPort {
  boolean tryLockExclusive(Long assetId);
}

package com.pawmento.community.application.port.in;

public interface HasPostAttachmentUseCase {

	boolean exists(Long assetId);

	long countByAssetId(Long assetId);
}

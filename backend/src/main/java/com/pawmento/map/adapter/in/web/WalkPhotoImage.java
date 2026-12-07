package com.pawmento.map.adapter.in.web;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class WalkPhotoImage {
	private static final int MAX_INPUT_BYTES = 2 * 1024 * 1024;
	private static final int MAX_SIDE = 1280;

	private WalkPhotoImage() {}

	static byte[] normalize(String encoded) {
		if (encoded == null) return null;
		if (encoded.length() > ((MAX_INPUT_BYTES + 2) / 3) * 4) throw invalid();
		try {
			byte[] bytes = Base64.getDecoder().decode(encoded);
			if (bytes.length == 0 || bytes.length > MAX_INPUT_BYTES) throw invalid();
			try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
				var readers = ImageIO.getImageReaders(stream);
				if (!readers.hasNext()) throw invalid();
				var reader = readers.next();
				try {
					if (!reader.getFormatName().equalsIgnoreCase("jpeg") && !reader.getFormatName().equalsIgnoreCase("png")) throw invalid();
					reader.setInput(stream, true, true);
					int width = reader.getWidth(0);
					int height = reader.getHeight(0);
					if (width <= 0 || height <= 0 || (long) width * height > 40_000_000) throw invalid();
					int step = Math.max(1, (Math.max(width, height) + MAX_SIDE - 1) / MAX_SIDE);
					var parameters = reader.getDefaultReadParam();
					parameters.setSourceSubsampling(step, step, 0, 0);
					var image = reader.read(0, parameters);
					var output = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
					var graphics = output.createGraphics();
					try {
						graphics.setColor(Color.WHITE);
						graphics.fillRect(0, 0, output.getWidth(), output.getHeight());
						graphics.drawImage(image, 0, 0, null);
					} finally {
						graphics.dispose();
					}
					var result = new ByteArrayOutputStream();
					if (!ImageIO.write(output, "jpeg", result)) throw invalid();
					return result.toByteArray();
				} finally {
					reader.dispose();
				}
			}
		} catch (IllegalArgumentException | IOException failure) {
			throw invalid();
		}
	}

	private static ResponseStatusException invalid() {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, "2MB 이하의 JPG 또는 PNG 사진을 선택해 주세요.");
	}
}

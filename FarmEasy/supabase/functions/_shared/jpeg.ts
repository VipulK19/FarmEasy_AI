import jpeg from "npm:jpeg-js@0.4.4";

// Decode fully, then encode only pixels. Never copy the source EXIF or comments.
export function cleanJpeg(bytes: Uint8Array, limit: number, side: number): Uint8Array | null {
  if (bytes.length < 4 || bytes.length > limit || bytes[0] !== 255 || bytes[1] !== 216 ||
      bytes.at(-2) !== 255 || bytes.at(-1) !== 217) return null;
  try {
    const {width, height, data} = jpeg.decode(bytes, {
      useTArray:true, tolerantDecoding:false, maxMemoryUsageInMB:64,
      maxResolutionInMP:side*side/1_000_000
    });
    if (!width || !height || width>side || height>side || data.length !== width*height*4) return null;
    const result = jpeg.encode({width,height,data},85).data;
    return result.length <= limit ? new Uint8Array(result) : null;
  } catch { return null; }
}

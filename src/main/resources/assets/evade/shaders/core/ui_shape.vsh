#version 330
//#if MC26
//$$ #extension GL_ARB_separate_shader_objects : require
//#else
//#endif

// Evade's GUI shape primitive (see net.evadeclient.render.ui.UiShape). One quad per shape; every parameter rides in
// the vertex attributes (identical on all four corners) so thousands of shapes batch into one draw.
// The uniform blocks are copies of dynamictransforms.glsl and projection.glsl, like vanilla's gui.vsh.
//#if MC26
//$$ layout(std140) uniform DynamicTransforms {
//$$     mat4 ModelViewMat;
//$$     mat4 TextureMat;
//$$     vec4 ColorModulator;
//$$     vec3 ModelOffset;
//$$ };
//#else
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};
//#endif
layout(std140) uniform Projection {
    mat4 ProjMat;
};

//#if MC26
//$$ layout(location = 0) in vec3 Position;
//$$ layout(location = 1) in vec4 Color;      // colour A (fill, or shadow / glow colour), straight alpha
//$$ layout(location = 2) in vec2 UV0;        // this corner relative to the shape centre, in device pixels
//$$ layout(location = 3) in vec4 ShapeA;     // half width, half height, border width (device px), mode flags
//$$ layout(location = 4) in vec4 ShapeR;     // corner radii TL, TR, BR, BL (device px)
//$$ layout(location = 5) in vec4 ShapeG;     // gradient: linear (gx, gy, start, kind) / radial (cx, cy, r, kind); arc: (a0, sweep, thickness, kind)
//$$ layout(location = 6) in vec4 ShapeL;     // fill: rim alpha, inner shade, grain, highlight x | shadow: -, -, sigma, offset y | glass: specular, inner shadow, grain, cursor amount
//$$ layout(location = 7) in vec4 ShapeM;     // morph offset x, y and blend radius (device px) | glass: most backdrop luminance
//$$ layout(location = 8) in uvec4 ColorB;    // colour B (gradient end), 0..255
//$$ layout(location = 9) in uvec4 ColorC;    // border colour, 0..255
//$$ 
//$$ layout(location = 0) out vec2 local;
//$$ layout(location = 1) flat out vec4 colA;
//$$ layout(location = 2) flat out vec4 colB;
//$$ layout(location = 3) flat out vec4 colC;
//$$ layout(location = 4) flat out vec4 shapeA;
//$$ layout(location = 5) flat out vec4 shapeR;
//$$ layout(location = 6) flat out vec4 shapeG;
//$$ layout(location = 7) flat out vec4 shapeL;
//$$ layout(location = 8) flat out vec4 shapeM;
//$$ layout(location = 9) out vec2 screenUV;  // this pixel in the framebuffer, 0..1 (GL orientation): where the glass reads its backdrop
//#else
in vec3 Position;
in vec4 Color;      // colour A (fill, or shadow / glow colour), straight alpha
in vec2 UV0;        // this corner relative to the shape centre, in device pixels
in vec4 ShapeA;     // half width, half height, border width (device px), mode flags
in vec4 ShapeR;     // corner radii TL, TR, BR, BL (device px)
in vec4 ShapeG;     // gradient: linear (gx, gy, start, kind) / radial (cx, cy, r, kind); arc: (a0, sweep, thickness, kind)
in vec4 ShapeL;     // fill: rim alpha, inner shade, grain, highlight x | shadow: -, -, sigma, offset y | glass: specular, inner shadow, grain, cursor amount
in vec4 ShapeM;     // morph offset x, y and blend radius (device px) | glass: most backdrop luminance
in uvec4 ColorB;    // colour B (gradient end), 0..255
in uvec4 ColorC;    // border colour, 0..255

out vec2 local;
flat out vec4 colA;
flat out vec4 colB;
flat out vec4 colC;
flat out vec4 shapeA;
flat out vec4 shapeR;
flat out vec4 shapeG;
flat out vec4 shapeL;
flat out vec4 shapeM;
out vec2 screenUV;  // this pixel in the framebuffer, 0..1 (GL orientation): where the glass reads its backdrop
//#endif

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    screenUV = gl_Position.xy / gl_Position.w * 0.5 + 0.5;
    local = UV0;
    colA = Color * ColorModulator;
    colB = vec4(ColorB) / 255.0 * ColorModulator;
    colC = vec4(ColorC) / 255.0 * ColorModulator;
    shapeA = ShapeA;
    shapeR = ShapeR;
    shapeG = ShapeG;
    shapeL = ShapeL;
    shapeM = ShapeM;
}

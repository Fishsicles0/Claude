#version 330
//#if MC26
//$$ #extension GL_ARB_separate_shader_objects : require
//#else
//#endif

// Vanilla's entity vertex shader plus what the material finishes need: the position and normal in the same space.

//#if MC26
//$$ #include <minecraft:light.glsl>
//$$ #include <minecraft:fog.glsl>
//$$ #include <minecraft:dynamictransforms.glsl>
//$$ #include <minecraft:projection.glsl>
//$$ #include <minecraft:sample_lightmap.glsl>
//#else
#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
//#endif

//#if MC26
//$$ layout(location = 0) in vec3 Position;
//$$ layout(location = 1) in vec4 Color;
//$$ layout(location = 2) in vec2 UV0;
//$$ layout(location = 3) in ivec2 UV1;
//$$ layout(location = 4) in ivec2 UV2;
//$$ layout(location = 5) in vec3 Normal;
//#else
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;
//#endif

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

//#if MC26
//$$ layout(location = 0) out float sphericalVertexDistance;
//$$ layout(location = 1) out float cylindricalVertexDistance;
//$$ layout(location = 2) out vec4 tint;
//$$ layout(location = 3) out vec2 faceLight;
//$$ layout(location = 4) out vec4 lightMapColor;
//$$ layout(location = 5) out vec4 overlayColor;
//$$ layout(location = 6) out vec2 texCoord0;
//$$ layout(location = 7) out vec3 toEye;
//$$ layout(location = 8) out vec3 surfaceNormal;
//#else
out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec4 tint;
out vec2 faceLight;     // vanilla's two-light term for the front and the back of the face
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;
out vec3 toEye;
out vec3 surfaceNormal;
//#endif

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);

    vec2 light = minecraft_compute_light(Light0_Direction, Light1_Direction, Normal);
    faceLight = vec2(minecraft_mix_light_separate(light, vec4(1.0)).r, minecraft_mix_light_separate(-light, vec4(1.0)).r);
    tint = Color;
//#if MC26
//$$ lightMapColor = sample_lightmap(Sampler2, UV2);
//#else
    lightMapColor = texelFetch(Sampler2, UV2 / 16, 0);
//#endif
    overlayColor = texelFetch(Sampler1, UV1, 0);
    texCoord0 = UV0;
    surfaceNormal = Normal;
    // In the world the eye is the origin. The Wardrobe preview is orthographic: every ray runs along the view's z axis.
    toEye = ProjMat[3][3] == 0.0 ? -Position : transpose(mat3(ModelViewMat)) * vec3(0.0, 0.0, 1.0);
}

#version 150

// Finishes need shader includes that 1.21.5 doesn't have. One missing include fails the whole resource load (and the
// game then drops every resource pack you picked), so this version ships a plain stand-in that nothing draws with.
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}

#include "../app/src/main/cpp/recorder.h"
#include <fcntl.h>
#include <cstdio>
#include <cmath>
int main(){ int fd=open("/tmp/claude-0/t.wav",O_RDWR|O_CREAT|O_TRUNC,0644); WavWriter w; w.start(fd,48000,2,16,1ull<<32);
 float b[9600]; for(int i=0;i<4800;i++){ b[2*i]=0.5f*sinf(i*0.1f); b[2*i+1]=b[2*i]; } for(int k=0;k<10;k++) w.writeFloat(b,4800); printf("%llu\n",(unsigned long long)w.stop()); }

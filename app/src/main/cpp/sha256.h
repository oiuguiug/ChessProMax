#ifndef SHA256_H
#define SHA256_H
#include <stddef.h>
#ifdef __cplusplus
extern "C" {
#endif
void sha256_hex(const unsigned char* data, size_t len, char out[65]);
#ifdef __cplusplus
}
#endif
#endif

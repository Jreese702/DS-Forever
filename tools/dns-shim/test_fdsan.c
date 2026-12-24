/*
 * Host probe for the DNS shim's file handle check switch (issue 753): glibc has
 * no fdsan, so this program stands in for bionic's setter and says which level
 * it holds when main() starts.  Run through tools/dns-shim/test.sh.
 */
#include <stdio.h>
#include <stdlib.h>

static int level = 3; /* ANDROID_FDSAN_ERROR_LEVEL_FATAL */

int android_fdsan_set_error_level(int new_level)
{
    int old = level;
    level = new_level;
    return old;
}

int main(int argc, char **argv)
{
    int want = argc > 1 ? atoi(argv[1]) : 3;
    if (level != want)
    {
        printf("FAIL: file handle check level %d, expected %d\n", level, want);
        return 1;
    }
    return 0;
}

# Sourced by build.sh. version_code NAME prints the Android versionCode for a versionName MAJOR.MINOR.PATCH:
# MAJOR*1000000 + MINOR*10000 + PATCH*100. It does not depend on git history, so a fresh export builds the same number.
# MINOR and PATCH must be 0-99, and the result must be above 1100 (the old commit-count builds on the car).
version_code() {
    local re='^([0-9]+)\.([0-9]{1,2})\.([0-9]{1,2})$'
    if [[ ! "$1" =~ $re ]]; then echo "versionName $1 must be MAJOR.MINOR.PATCH with MINOR and PATCH from 0 to 99" >&2; return 1; fi
    local code=$(( 10#${BASH_REMATCH[1]} * 1000000 + 10#${BASH_REMATCH[2]} * 10000 + 10#${BASH_REMATCH[3]} * 100 ))
    if [ "$code" -le 1100 ]; then echo "versionName $1 gives build number $code; it must be above 1100 (older builds on the car)" >&2; return 1; fi
    echo "$code"
}

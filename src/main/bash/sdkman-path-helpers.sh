#!/usr/bin/env bash

#
#   Copyright 2021 Marco Vermeulen
#
#   Licensed under the Apache License, Version 2.0 (the "License");
#   you may not use this file except in compliance with the License.
#   You may obtain a copy of the License at
#
#       http://www.apache.org/licenses/LICENSE-2.0
#
#   Unless required by applicable law or agreed to in writing, software
#   distributed under the License is distributed on an "AS IS" BASIS,
#   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
#   See the License for the specific language governing permissions and
#   limitations under the License.
#

function __sdkman_path_contains() {
	local candidate exists

	candidate="$1"
	exists="$(echo "$PATH" | grep "$candidate")"
	if [[ -n "$exists" ]]; then
		echo 'true'
	else
		echo 'false'
	fi
}

function __sdkman_add_to_path() {
	local candidate present

	candidate="$1"

	present=$(__sdkman_path_contains "$candidate")
	if [[ "$present" == 'false' ]]; then
		PATH="$SDKMAN_CANDIDATES_DIR/$candidate/current/bin:$PATH"
	fi
}

function __sdkman_replace_path_entry() {
	local old_entry new_entry remaining entry new_path

	old_entry="$1"
	new_entry="$2"
	remaining="${PATH}:"
	new_path=""

	while [[ -n "$remaining" ]]; do
		entry="${remaining%%:*}"
		remaining="${remaining#*:}"
		if [[ "$entry" == "$old_entry" || "$entry" == "$old_entry"/* ]]; then
			entry="${new_entry}${entry#"$old_entry"}"
		fi
		new_path="${new_path}:${entry}"
	done

	export PATH="${new_path#:}"
}

function __sdkman_set_candidate_home() {
	local candidate version upper_candidate

	candidate="$1"
	version="$2"

	upper_candidate=$(echo "$candidate" | tr '[:lower:]' '[:upper:]')
	export "${upper_candidate}_HOME"="${SDKMAN_CANDIDATES_DIR}/${candidate}/${version}"
}

function __sdkman_export_candidate_home() {
	local candidate_name candidate_dir ucase_candidate_name

	candidate_name="$1"
	candidate_dir="$2"

	if [ "$zsh_shell" = true ]; then
		ucase_candidate_name="${candidate_name:u}"
	elif [ "$bash_shell" = true ] && [ "${BASH_VERSINFO[0]:-0}" -ge 4 ]; then
		# ${var^^} uppercase expansion requires bash 4+. macOS still ships
		# bash 3.2, where it raises "${candidate_name^^}: bad substitution".
		# bash < 4 falls through to the portable tr branch below.
		ucase_candidate_name="${candidate_name^^}"
	else
		ucase_candidate_name="$(printf %s "$candidate_name" | tr '[:lower:]' '[:upper:]')"
	fi

	export "${ucase_candidate_name}_HOME=$candidate_dir"
}

function __sdkman_prepend_candidate_to_path() {
	local candidate_dir

	candidate_dir="$1"

	if [ -d "${candidate_dir}/bin" ]; then
		candidate_dir="${candidate_dir}/bin"
	fi
	[[ ":$PATH:" == *":$candidate_dir:"* ]] || PATH="${candidate_dir}:${PATH}"
}

function __sdkman_link_candidate_version() {
	local candidate version

	candidate="$1"
	version="$2"

	# Change the 'current' symlink for the candidate, hence affecting all shells.
	if [[ -L "${SDKMAN_CANDIDATES_DIR}/${candidate}/current" || -d "${SDKMAN_CANDIDATES_DIR}/${candidate}/current" ]]; then
		rm -rf "${SDKMAN_CANDIDATES_DIR}/${candidate}/current"
	fi

	ln -s "${version}" "${SDKMAN_CANDIDATES_DIR}/${candidate}/current"
}
